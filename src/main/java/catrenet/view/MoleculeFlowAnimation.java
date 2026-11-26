/*
 *  MoleculeFlowAnimation.java Copyright (C) 2024 Daniel H. Huson
 *
 *  (Some files contain contributions from other authors, who are then mentioned separately.)
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package catrenet.view;

import catrenet.algorithm.Utilities;
import catrenet.model.MoleculeType;
import catrenet.model.Reaction;
import catrenet.window.Document;
import javafx.animation.PathTransition;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Service;
import javafx.concurrent.Task;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.text.Text;
import javafx.util.Duration;
import jloda.fx.control.RichTextLabel;
import jloda.fx.util.ColorSchemeManager;
import jloda.fx.util.SelectionEffect;
import jloda.graph.*;
import jloda.util.CollectionUtils;
import jloda.util.IteratorUtils;
import jloda.util.Triplet;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * run simulation on graph
 * <p>
 * Food molecules send out molecules, and a reaction fires when a molecule of each of its reactants has arrived. Once
 * a catalyst has arrived, it does so at the full rate, that is, every time. Until then it runs at the low rate: it
 * fires at most once in a given number of ticks of the pump (20, about four seconds), or, in the Max CAF animation,
 * not at all. Molecules that arrive in between wait, and the reaction fires again as soon as it may.
 * The low rate limits how often a reaction fires, not how much it uses: if a reaction needed many
 * molecules of each reactant for one firing, then ever fewer molecules would be passed on along a chain of
 * uncatalyzed reactions, and a catalyst at the end of such a chain could take more than an hour to arrive.
 * <p>
 * In the Max CAF animation, the reactions that fire are exactly those of the max CAF. In the Max RAF animation, the
 * reactions that reach the full rate are those whose reactants and catalysts can be made from the food set by all
 * reactions, catalyzed or not. This is what one pass of the max RAF algorithm keeps, and it can be more than the
 * max RAF: a reaction that is never catalyzed goes on at the low rate, and what it makes keeps other reactions going.
 * So the Max RAF and Max Pseudo RAF animations run in rounds, as the algorithms do. A round ends when all reactions
 * that can reach the full rate have been catalyzed. The other reactions are then switched off and the animation
 * starts again with the remaining ones, until a round switches off no reaction. The reactions that remain are
 * exactly those of the max RAF, or of the max pseudo RAF.
 * Daniel Huson, 7.2019
 */
public class MoleculeFlowAnimation {
    private static final double DIMMED = 0.2; // opacity of reactions that have been switched off
    static private final Random random = new Random();

    public enum Model {MaxRAF, MaxCAF, MaxPseudoRAF}

    private final BooleanProperty playing = new SimpleBooleanProperty(false);
    private final ObjectProperty<Model> model = new SimpleObjectProperty<>(Model.MaxRAF);

    // the low rate: a reaction that is not catalyzed, or is inhibited, fires at most once in this many ticks of the pump
    private final IntegerProperty lowRateInterval = new SimpleIntegerProperty(20);

    private final BooleanProperty animateInhibitions = new SimpleBooleanProperty(false);

    private final BooleanProperty moveLabels = new SimpleBooleanProperty(false);
    private final BooleanProperty multiColorMovingParts = new SimpleBooleanProperty(true);

    private final ObservableList<Color> colorScheme = FXCollections.observableArrayList(ColorSchemeManager.getInstance().getColorScheme("Retro29"));

    private final Document doc;
    private final Graph graph;
    private final NodeSet foodNodes;
    private final EdgeArray<EdgeView> edge2view;
    private final EdgeIntArray edge2totalCount;
    private final EdgeIntArray edge2currentCount;
    private final Group world;

    private int run = 0; // counts the runs of the animation, and the rounds within a run: molecules of an earlier one are ignored

    private final AtomicLong ticks = new AtomicLong(); // the ticks of the pump
    private final Map<Node, long[]> lastLowRateFiring = new HashMap<>(); // reaction -> tick at which it last fired at the low rate, forward and backward
    private final Map<Node, boolean[]> lowRateFiringPending = new HashMap<>(); // reaction -> will be looked at again when it may fire, forward and backward

    // the rounds of the Max RAF and Max Pseudo RAF animations:
    private final Set<Node> switchedOff = ConcurrentHashMap.newKeySet(); // reactions that have been switched off, also read by the pump
    private final Set<Node> activeReactions = new LinkedHashSet<>(); // the reactions of the current round
    private Set<Node> expected = new LinkedHashSet<>(); // the reactions that will reach the full rate in the current round
    private final Set<Node> awaiting = new HashSet<>(); // those of them that have not yet been catalyzed
    private boolean lastRound = false; // no reaction will be switched off at the end of the current round
    private boolean lastRoundReported = false;
    private int roundNumber = 0;
    private final AtomicInteger ticksInRound = new AtomicInteger(); // counted by the pump

    private Consumer<String> messageConsumer = message -> {
    };
    private BiConsumer<Node, Double> nodeOpacitySetter = (v, opacity) -> {
    };
    /**
     * setup molecule flow simulation
     *
     */
    public MoleculeFlowAnimation(Document doc, Graph graph, NodeSet foodNodes, EdgeArray<EdgeView> edge2Group, Group world) {
        this.doc = doc;
        this.graph = graph;
        this.foodNodes = foodNodes;
        this.edge2view = edge2Group;
        this.world = world;
        edge2totalCount = new EdgeIntArray(graph);
        edge2currentCount = new EdgeIntArray(graph);

        // this service pumps molecules into the system
        final Service<Boolean> service = new Service<>() {
            protected Task<Boolean> createTask() {
                return new Task<>() {
                    @Override
                    protected Boolean call() throws Exception {
                        int count = 0;

                        while (!isCancelled()) {
                            Thread.sleep(Math.round(nextGaussian(random, 200, 20, true)));
                            count++;
                            ticks.incrementAndGet();
                            ticksInRound.incrementAndGet();
                            Platform.runLater(MoleculeFlowAnimation.this::checkRound);
                            for (var v : CollectionUtils.randomize(foodNodes, random)) {
                                for (var e : IteratorUtils.randomize(v.adjacentEdges(), random)) {
                                    if (!isUsable(e))
                                        continue; // leads to a reaction that has been switched off
                                    if (e.getInfo() == EdgeType.Reactant || e.getInfo() == EdgeType.ReactantReversible || e.getInfo() == EdgeType.Catalyst || (isAnimateInhibitions() && e.getInfo() == EdgeType.Inhibitor)) {
                                        Platform.runLater(() -> animateEdge(e, false, ((MoleculeType) e.getSource().getInfo()).getName(), edge2totalCount, edge2currentCount, edge2Group, world));
                                        break;
                                    } else if (e.getInfo() == EdgeType.ProductReversible) {
                                        Platform.runLater(() -> animateEdge(e, true, ((MoleculeType) e.getTarget().getInfo()).getName(), edge2totalCount, edge2currentCount, edge2Group, world));
                                        break;
                                    }
                                }
                            }
                            // in a pseudo RAF, need to pump molecules into none-food nodes, as well, to get things going.
                            // Only molecules that some reaction produces arise in this way: a pseudo RAF needs each
                            // reactant and catalyst to be food or a product of one of its reactions
                            if (getModel() == Model.MaxPseudoRAF && count >= getLowRateInterval()) {
                                count = 0;

                                loop:
                                for (var v : IteratorUtils.randomize(graph.nodes(), random)) {
                                    if (!foodNodes.contains(v) && v.getInfo() instanceof MoleculeType && isProduced(v)) {
                                        for (var e : IteratorUtils.randomize(v.adjacentEdges(), random)) {
                                            if (!isUsable(e))
                                                continue;
                                            if (e.getInfo() == EdgeType.Reactant || e.getInfo() == EdgeType.ReactantReversible || e.getInfo() == EdgeType.Catalyst || (isAnimateInhibitions() && e.getInfo() == EdgeType.Inhibitor)) {
                                                Platform.runLater(() -> animateEdge(e, false, ((MoleculeType) e.getSource().getInfo()).getName(), edge2totalCount, edge2currentCount, edge2Group, world));
                                                break loop;
                                            } else if (e.getInfo() == EdgeType.ProductReversible) {
                                                Platform.runLater(() -> animateEdge(e, true, ((MoleculeType) e.getTarget().getInfo()).getName(), edge2totalCount, edge2currentCount, edge2Group, world));
                                                break loop;
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        return Boolean.TRUE;
                    }
                };
            }
        };

        service.setOnFailed(e ->
                System.err.println("Failed: " + service.getException()));

        playing.addListener((c, o, n) -> {
			if (n) {
				// start each run with a clean slate: molecule counts left over from a previous
				// animation (e.g. a Max RAF run) must not carry into this one. Otherwise a
				// catalyst edge could still read as "present" and let a reaction fire that this
				// model should suppress - e.g. a Max CAF run would then behave like a Max RAF.
				edge2totalCount.clear();
				edge2currentCount.clear();
				lastLowRateFiring.clear();
				lowRateFiringPending.clear();
				run++;
				startRounds();
                service.restart();
			} else {
                service.cancel();
                edge2totalCount.clear();
				lastLowRateFiring.clear();
				lowRateFiringPending.clear();
				// show the reactions that were switched off again
				switchedOff.clear();
				activeReactions.clear();
				awaiting.clear();
				updateOpacities();
            }
        });

        multiColorMovingParts.addListener((c, o, n) -> {
            if (n)
                colorScheme.setAll(ColorSchemeManager.getInstance().getColorScheme("Retro29"));
            else
                colorScheme.setAll(Color.GRAY);
        });
    }

    /**
     * animate an edge
     *
     */
    private void animateEdge(Edge edge, boolean reverse, String label, EdgeIntArray edge2totalCount, EdgeIntArray edge2currentCount, EdgeArray<EdgeView> edge2view, Group world) {
        if (edge.getOwner() == null || !isUsable(edge) || edge2currentCount.getInt(edge) >= 10)
            return;

        label = doc.getDisplayLabel(label);

        final var thisRun = run;

        final Path path = ReactionGraphView.getPath(edge2view.get(edge));

        if (path != null) {
            final javafx.scene.Node movingPart;
            if (isMoveLabels()) {
                if (doc.isUseDisplayLabels()) {
                    var text = new RichTextLabel(label);
                    text.setFontFamily(ReactionGraphView.getFont().getFamily());
                    text.setFontSize(ReactionGraphView.getFont().getSize());
                    text.setTextFill(colorScheme.get(Math.abs(label.hashCode()) % colorScheme.size()));
                    movingPart = text;

                } else {
                    var text = new Text(label);
                    text.setFont(ReactionGraphView.getFont());
                    text.setFill(colorScheme.get(Math.abs(label.hashCode()) % colorScheme.size()));
                    movingPart = text;
                }
            } else {
                var shape = new Rectangle(7, 5);
                var color = colorScheme.get(Math.abs(label.hashCode()) % colorScheme.size());
                shape.setFill(color);
                shape.setStroke(color);
                shape.setMouseTransparent(true);
                movingPart = shape;
            }

            var pathTransition = new PathTransition(Duration.seconds(2), path, movingPart);
            if (!isMoveLabels())
                pathTransition.setOrientation(PathTransition.OrientationType.ORTHOGONAL_TO_TANGENT);

            edge2currentCount.increment(edge);

            pathTransition.setOnFinished(e -> {
                world.getChildren().remove(movingPart);
                final var current = (playing.get() && thisRun == run); // not a molecule that was under way when the animation was stopped or restarted
                if (edge.getOwner() != null) {
					// only accumulate counts while playing: a molecule still in flight when the
					// animation is stopped must not re-populate edge2totalCount after it was cleared.
					// A molecule is counted where it is waiting to take part in a reaction, that is, when it arrives at a
					// reaction or at the node of a catalyst such as a&b. One that arrives at a molecule node is not counted:
					// on the edges of a two-way reaction, molecules travel in both directions
					final var arrivedAt = (reverse ? edge.getSource() : edge.getTarget()).getInfo();
					if (current && (arrivedAt instanceof Reaction || arrivedAt instanceof ReactionGraphView.AndNode))
						edge2totalCount.increment(edge);
					if (current && arrivedAt instanceof Reaction && edge.getInfo() == EdgeType.Catalyst)
						awaiting.remove(edge.getTarget()); // this reaction is catalyzed from now on
                    if (thisRun == run)
                        edge2currentCount.decrement(edge);
                }
                if (edge.getOwner() != null && current) {
                    if (movingPart instanceof Shape shape)
                        path.setEffect(SelectionEffect.create(((Color) shape.getFill()).deriveColor(1, 1, 1, 0.2)));
                    else if (movingPart instanceof RichTextLabel richTextLabel)
                        path.setEffect(SelectionEffect.create(((Color) richTextLabel.getTextFill()).deriveColor(1, 1, 1, 0.2)));

                    for (var triplet : computeEdgesReadyToFire(edge, reverse ? edge.getSource() : edge.getTarget(), edge2totalCount)) {
                        animateEdge(triplet.getFirst(), triplet.getSecond(), triplet.getThird(), edge2totalCount, edge2currentCount, edge2view, world);
                    }
                } else
                    path.setEffect(null);

            });

            if (reverse) {
                pathTransition.setRate(-pathTransition.getRate());
                pathTransition.jumpTo(pathTransition.getDuration());
            }

            final PauseTransition pauseTransition = new PauseTransition(Duration.millis(200));
            pauseTransition.setOnFinished(z -> {
                pathTransition.play();
                Platform.runLater(() -> world.getChildren().add(movingPart));
            });
            pauseTransition.play();
        }
    }

    /**
     * compute all edges ready to fire
     *
     * @return edges ready to fire
     */
    private ArrayList<Triplet<Edge, Boolean, String>> computeEdgesReadyToFire(Edge e, Node v, EdgeIntArray edge2count) {
        final ArrayList<Triplet<Edge, Boolean, String>> emptyList = new ArrayList<>();

        if (v.getInfo() instanceof Reaction) {
            if (switchedOff.contains(v))
                return emptyList;

            boolean hasCatalyst = false;
            boolean hasInhibitor = false;

            for (Edge f : v.inEdges()) {
                if (f.getInfo() == EdgeType.Catalyst && edge2count.getInt(f) > 0) {
                    hasCatalyst = true;
                } else if (isAnimateInhibitions() && f.getInfo() == EdgeType.Inhibitor && edge2count.getInt(f) > 0) {
                    hasInhibitor = true;
                }
            }
            // a reaction that is catalyzed and not inhibited runs at the full rate: it fires whenever a molecule of each
            // reactant has arrived. In a CAF, a reaction always requires a catalyst and can never run with inhibition.
            // In the other cases, it runs at the low rate: it fires at most once in a number of ticks, in each direction
            final boolean fullRate = (hasCatalyst && !hasInhibitor);
            final boolean backward = (e.getInfo() == EdgeType.ProductReversible);
            if (!fullRate && getModel() == Model.MaxCAF)
                return emptyList;

            if (e.getInfo() == EdgeType.Reactant) {
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.Reactant && edge2count.getInt(f) <= 0)
                        return emptyList;
                }
                if (!fullRate && mustWaitAtLowRate(e, v, backward))
                    return emptyList;
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.Reactant)
                        edge2count.decrement(f);
                }
                if (!fullRate)
                    setLowRateFiring(v, backward);
                final ArrayList<Triplet<Edge, Boolean, String>> result = new ArrayList<>();
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.Product)
                        result.add(new Triplet<>(f, false, ((MoleculeType) f.getTarget().getInfo()).getName()));
                }
                return result;
            } else if (e.getInfo() == EdgeType.ReactantReversible) {
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.ReactantReversible) {
                        if (edge2count.getInt(f) <= 0)
                            return emptyList;
                    }
                }
                if (!fullRate && mustWaitAtLowRate(e, v, backward))
                    return emptyList;
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.ReactantReversible)
                        edge2count.decrement(f);
                }
                if (!fullRate)
                    setLowRateFiring(v, backward);
                final ArrayList<Triplet<Edge, Boolean, String>> result = new ArrayList<>();
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.ProductReversible)
                        result.add(new Triplet<>(f, false, ((MoleculeType) f.getTarget().getInfo()).getName()));
                }
                return result;
            } else if (e.getInfo() == EdgeType.ProductReversible) {
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.ProductReversible && edge2count.getInt(f) <= 0)
                        return emptyList;
                }
                if (!fullRate && mustWaitAtLowRate(e, v, backward))
                    return emptyList;
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.ProductReversible)
                        edge2count.decrement(f);
                }
                if (!fullRate)
                    setLowRateFiring(v, backward);
                final ArrayList<Triplet<Edge, Boolean, String>> result = new ArrayList<>();
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.ReactantReversible)
                        result.add(new Triplet<>(f, true, ((MoleculeType) f.getSource().getInfo()).getName()));
                }
                return result;
            }
        } else if (v.getInfo() instanceof ReactionGraphView.AndNode) {
            for (Edge f : v.inEdges()) {
                if (edge2count.getInt(f) <= 0)
                    return emptyList;
            }
            final StringBuilder buf = new StringBuilder();
            for (Edge f : v.inEdges()) {
                edge2count.decrement(f);
                if (buf.length() > 0)
                    buf.append("&");
                buf.append(((MoleculeType) f.getSource().getInfo()).getName());
            }
            final ArrayList<Triplet<Edge, Boolean, String>> result = new ArrayList<>();
			for (Edge f : IteratorUtils.randomize(v.outEdges(), random)) {
				if (isUsable(f))
					return new ArrayList<>(Collections.singletonList(new Triplet<>(f, false, buf.toString())));
			}
            return result;
        } else if (v.getInfo() instanceof MoleculeType) {
			for (Edge f : IteratorUtils.randomize(v.adjacentEdges(), random)) {
				if (!isUsable(f))
					continue; // leads to a reaction that has been switched off
				if (f.getInfo() == EdgeType.Reactant || f.getInfo() == EdgeType.ReactantReversible || f.getInfo() == EdgeType.Catalyst || (isAnimateInhibitions() && f.getInfo() == EdgeType.Inhibitor)) {
					return new ArrayList<>(Collections.singletonList(new Triplet<>(f, false, ((MoleculeType) f.getSource().getInfo()).getName())));
				} else if (f.getInfo() == EdgeType.ProductReversible) {
					return new ArrayList<>(Collections.singletonList(new Triplet<>(f, true, ((MoleculeType) f.getTarget().getInfo()).getName())));
				}
			}
        }
        return emptyList;
    }

    /**
     * must this reaction wait, because it has fired at the low rate in the last few ticks, in the given direction? If
     * so, it is looked at again as soon as it may fire, so that the molecules that have arrived are not left waiting
     * until the next one arrives
     *
     * @param e an edge along which a reactant of this direction arrives
     */
    private boolean mustWaitAtLowRate(Edge e, Node v, boolean backward) {
        final var direction = (backward ? 1 : 0);
        final var last = lastLowRateFiring.get(v);
        final var ticksToWait = (last == null ? 0 : last[direction] + getLowRateInterval() - ticks.get());
        if (ticksToWait <= 0)
            return false;

        final var pending = lowRateFiringPending.computeIfAbsent(v, k -> new boolean[2]);
        if (!pending[direction]) {
            pending[direction] = true;
            final var thisRun = run;
            final var pause = new PauseTransition(Duration.millis(200 * ticksToWait));
            pause.setOnFinished(z -> {
                pending[direction] = false;
                if (playing.get() && thisRun == run && e.getOwner() != null) {
                    for (var triplet : computeEdgesReadyToFire(e, v, edge2totalCount)) {
                        animateEdge(triplet.getFirst(), triplet.getSecond(), triplet.getThird(), edge2totalCount, edge2currentCount, edge2view, world);
                    }
                }
            });
            pause.play();
        }
        return true;
    }

    /**
     * notes that this reaction has just fired at the low rate, in the given direction
     */
    private void setLowRateFiring(Node v, boolean backward) {
        lastLowRateFiring.computeIfAbsent(v, k -> new long[]{Long.MIN_VALUE / 2, Long.MIN_VALUE / 2})[backward ? 1 : 0] = ticks.get();
    }

    /**
     * can molecules travel along this edge? Not, if it belongs to a reaction that has been switched off
     */
    private boolean isUsable(Edge e) {
        if (switchedOff.isEmpty())
            return true;
        if (e.getInfo() == EdgeType.Product || e.getInfo() == EdgeType.ProductReversible)
            return !switchedOff.contains(e.getSource());
        final var target = e.getTarget();
        if (target.getInfo() instanceof Reaction)
            return !switchedOff.contains(target);
        if (target.getInfo() instanceof ReactionGraphView.AndNode) { // a catalyst such as a&b: usable for one of its reactions?
            for (var f : target.outEdges()) {
                if (!switchedOff.contains(f.getTarget()))
                    return true;
            }
            return false;
        }
        return true;
    }

    /**
     * is this molecule produced by a reaction that has not been switched off? A two-way reaction also produces its reactants
     */
    private boolean isProduced(Node v) {
        for (var e : v.inEdges()) {
            if ((e.getInfo() == EdgeType.Product || e.getInfo() == EdgeType.ProductReversible) && !switchedOff.contains(e.getSource()))
                return true;
        }
        for (var e : v.outEdges()) {
            if (e.getInfo() == EdgeType.ReactantReversible && !switchedOff.contains(e.getTarget()))
                return true;
        }
        return false;
    }

    /**
     * starts the first round of the Max RAF or Max Pseudo RAF animation. The Max CAF animation needs no rounds
     */
    private void startRounds() {
        switchedOff.clear();
        activeReactions.clear();
        awaiting.clear();
        expected = new LinkedHashSet<>();
        lastRound = false;
        lastRoundReported = false;
        roundNumber = 0;
        updateOpacities();
        if (getModel() != Model.MaxCAF) {
            for (var v : graph.nodes()) {
                if (v.getInfo() instanceof Reaction)
                    activeReactions.add(v);
            }
            beginRound();
        }
    }

    /**
     * begins a round with the reactions that have not been switched off: determines which of them will reach the full rate
     */
    private void beginRound() {
        roundNumber++;
        ticksInRound.set(0);
        expected = computeReactionsThatReachFullRate(activeReactions);
        awaiting.clear();
        awaiting.addAll(expected);
        lastRound = (expected.size() == activeReactions.size());
    }

    /**
     * determines the reactions that the animation of the given reactions brings to the full rate. In the Max RAF
     * animation, these are the reactions whose reactants and a catalyst are in the closure of the food set under the
     * given reactions, that is, what one pass of the max RAF algorithm keeps. In the Max Pseudo RAF animation, these
     * are the reactions whose reactants and a catalyst are food or products of the given reactions, that is, what one
     * pass of the max pseudo RAF algorithm keeps
     */
    private Set<Node> computeReactionsThatReachFullRate(Collection<Node> reactionNodes) {
        final var food = new HashSet<MoleculeType>();
        for (var v : foodNodes) {
            if (v.getInfo() instanceof MoleculeType moleculeType)
                food.add(moleculeType);
        }
        final var reactions = new ArrayList<Reaction>();
        final var reaction2node = new HashMap<Reaction, Node>();
        for (var v : reactionNodes) {
            reactions.add((Reaction) v.getInfo());
            reaction2node.put((Reaction) v.getInfo(), v);
        }
        final var available = (getModel() == Model.MaxPseudoRAF ? Utilities.addAllMentionedProducts(food, reactions) : Utilities.computeClosure(food, reactions));
        final var result = new LinkedHashSet<Node>();
        for (var reaction : Utilities.filterReactions(available, reactions)) {
            result.add(reaction2node.get(reaction));
        }
        return result;
    }

    /**
     * ends the current round, if all reactions that can reach the full rate in it have been catalyzed: the other
     * reactions are switched off and the animation starts again with the remaining ones. A round lasts at least twice
     * as many ticks as lie between two firings at the low rate, so that it can be seen what is switched off. Once a
     * round switches off no reaction, the remaining reactions are the max RAF, or the max pseudo RAF
     */
    private void checkRound() {
        if (!isPlaying() || getModel() == Model.MaxCAF || roundNumber == 0 || !awaiting.isEmpty())
            return;
        final var what = (getModel() == Model.MaxPseudoRAF ? "Max Pseudo RAF" : "Max RAF");
        if (lastRound) {
            if (!lastRoundReported) {
                lastRoundReported = true;
                final var round = (roundNumber == 1 ? "" : ", round " + roundNumber);
                if (activeReactions.isEmpty())
                    messageConsumer.accept("\nAnimate %s%s: no reaction remains, there is no %s".formatted(what, round, what.replace("Max ", "")));
                else if (activeReactions.size() == 1)
                    messageConsumer.accept("\nAnimate %s%s: the %s reaction is catalyzed, it forms the %s".formatted(what, round, roundNumber == 1 ? "one" : "remaining", what));
                else
                    messageConsumer.accept("\nAnimate %s%s: %s %d reactions are catalyzed, they form the %s".formatted(what, round, roundNumber == 1 ? "all" : "the remaining", activeReactions.size(), what));
            }
            return;
        }
        if (ticksInRound.get() < 2 * getLowRateInterval())
            return;

        final var removed = new ArrayList<String>();
        for (var v : activeReactions) {
            if (!expected.contains(v))
                removed.add(((Reaction) v.getInfo()).getName());
        }
        messageConsumer.accept("\nAnimate %s, round %d: switched off %d of %d reactions for lack of a reactant or a catalyst: %s%s.%s"
                .formatted(what, roundNumber, removed.size(), activeReactions.size(), String.join(", ", removed.subList(0, Math.min(20, removed.size()))), removed.size() > 20 ? ", ..." : "",
                        expected.isEmpty() ? "" : " Starting again with the remaining " + expected.size()));

        for (var v : activeReactions) {
            if (!expected.contains(v))
                switchedOff.add(v);
        }
        activeReactions.retainAll(expected);

        // start again: molecules that are under way are ignored when they arrive
        run++;
        edge2totalCount.clear();
        edge2currentCount.clear();
        lastLowRateFiring.clear();
        lowRateFiringPending.clear();
        for (var e : graph.edges()) {
            final var path = ReactionGraphView.getPath(edge2view.get(e));
            if (path != null)
                path.setEffect(null);
        }
        updateOpacities();
        beginRound();
    }

    /**
     * shows the reactions that have been switched off, and the molecules that only they use or make, faintly
     */
    private void updateOpacities() {
        for (var e : graph.edges()) {
            final var edgeView = edge2view.get(e);
            if (edgeView != null)
                edgeView.setOpacity(isUsable(e) ? 1.0 : DIMMED);
        }
        for (var v : graph.nodes()) {
            var active = false;
            if (v.getInfo() instanceof Reaction)
                active = !switchedOff.contains(v);
            else {
                for (var e : v.adjacentEdges()) {
                    if (isUsable(e)) {
                        active = true;
                        break;
                    }
                }
            }
            nodeOpacitySetter.accept(v, active || v.getDegree() == 0 ? 1.0 : DIMMED);
        }
    }

    /**
     * sets where to report the rounds of the animation
     */
    public void setMessageConsumer(Consumer<String> messageConsumer) {
        this.messageConsumer = messageConsumer;
    }

    /**
     * sets how to change the opacity of a node, used to show which reactions have been switched off
     */
    public void setNodeOpacitySetter(BiConsumer<Node, Double> nodeOpacitySetter) {
        this.nodeOpacitySetter = nodeOpacitySetter;
    }

    /**
     * gets the names of the reactions that have not been switched off in the rounds of the animation
     */
    public Set<String> getActiveReactionNames() {
        final var names = new TreeSet<String>();
        for (var v : graph.nodes()) {
            if (v.getInfo() instanceof Reaction reaction && !switchedOff.contains(v))
                names.add(reaction.getName());
        }
        return names;
    }

    public boolean isAnimateInhibitions() {
        return animateInhibitions.get();
    }

    public BooleanProperty animateInhibitionsProperty() {
        return animateInhibitions;
    }

    public void setAnimateInhibitions(boolean animateInhibitions) {
        this.animateInhibitions.set(animateInhibitions);
    }

    public static double nextGaussian(Random random, double mean, double stdDev, boolean nonNegative) {
        final double result = random.nextGaussian() * stdDev + mean;
        if (nonNegative && result < 0)
            return 0;
        else
            return result;
    }

    public boolean isPlaying() {
        return playing.get();
    }

    public BooleanProperty playingProperty() {
        return playing;
    }

    public void setPlaying(boolean playing) {
        this.playing.set(playing);
    }

    public Model getModel() {
        return model.get();
    }

    public ObjectProperty<Model> modelProperty() {
        return model;
    }

    public void setModel(Model model) {
        this.model.set(model);
    }

    public int getLowRateInterval() {
        return lowRateInterval.get();
    }

    public IntegerProperty lowRateIntervalProperty() {
        return lowRateInterval;
    }

    public void setLowRateInterval(int lowRateInterval) {
        this.lowRateInterval.set(lowRateInterval);
    }

    public boolean isMoveLabels() {
        return moveLabels.get();
    }

    public BooleanProperty moveLabelsProperty() {
        return moveLabels;
    }

    public void setMoveLabels(boolean moveLabels) {
        this.moveLabels.set(moveLabels);
    }

    public boolean isMultiColorMovingParts() {
        return multiColorMovingParts.get();
    }

    public BooleanProperty multiColorMovingPartsProperty() {
        return multiColorMovingParts;
    }

    public void setMultiColorMovingParts(boolean multiColorMovingParts) {
        this.multiColorMovingParts.set(multiColorMovingParts);
    }
}
