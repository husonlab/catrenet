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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/**
 * run simulation on graph
 * Daniel Huson, 7.2019
 */
public class MoleculeFlowAnimation {
    static private final Random random = new Random();

    public enum Model {MaxRAF, MaxCAF, MaxPseudoRAF}

    private final BooleanProperty playing = new SimpleBooleanProperty(false);
    private final ObjectProperty<Model> model = new SimpleObjectProperty<>(Model.MaxRAF);

    private final IntegerProperty uncatalyzedOrInhibitedThreshold = new SimpleIntegerProperty(20);

    private final BooleanProperty animateInhibitions = new SimpleBooleanProperty(false);

    private final BooleanProperty moveLabels = new SimpleBooleanProperty(false);
    private final BooleanProperty multiColorMovingParts = new SimpleBooleanProperty(true);

    private final ObservableList<Color> colorScheme = FXCollections.observableArrayList(ColorSchemeManager.getInstance().getColorScheme("Retro29"));

    private final Document doc;

    private int run = 0; // counts the runs of the animation
    /**
     * setup molecule flow simulation
     *
     */
    public MoleculeFlowAnimation(Document doc, Graph graph, NodeSet foodNodes, EdgeArray<EdgeView> edge2Group, Group world) {
        this.doc = doc;
        final EdgeIntArray edge2totalCount = new EdgeIntArray(graph);
        final EdgeIntArray edge2currentCount = new EdgeIntArray(graph);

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
                            for (var v : CollectionUtils.randomize(foodNodes, random)) {
                                for (var e : IteratorUtils.randomize(v.adjacentEdges(), random)) {
                                    if (e.getInfo() == EdgeType.Reactant || e.getInfo() == EdgeType.ReactantReversible || e.getInfo() == EdgeType.Catalyst || (isAnimateInhibitions() && e.getInfo() == EdgeType.Inhibitor)) {
                                        Platform.runLater(() -> animateEdge(e, false, ((MoleculeType) e.getSource().getInfo()).getName(), edge2totalCount, edge2currentCount, edge2Group, world));
                                        break;
                                    } else if (e.getInfo() == EdgeType.ProductReversible) {
                                        Platform.runLater(() -> animateEdge(e, true, ((MoleculeType) e.getTarget().getInfo()).getName(), edge2totalCount, edge2currentCount, edge2Group, world));
                                        break;
                                    }
                                }
                            }
                            // in a pseudo RAF, need to pump molecules into none-food nodes, as well, to get things going
                            if (getModel() == Model.MaxPseudoRAF && count == getUncatalyzedOrInhibitedThreshold()) {
                                count = 0;

                                loop:
                                for (var v : IteratorUtils.randomize(graph.nodes(), random)) {
                                    if (!foodNodes.contains(v) && v.getInfo() instanceof MoleculeType) {
                                        for (var e : IteratorUtils.randomize(v.adjacentEdges(), random)) {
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
				run++;
                service.restart();
			} else {
                service.cancel();
                edge2totalCount.clear();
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
        if (edge.getOwner() == null || edge2currentCount.getInt(edge) >= 10)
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
            boolean hasCatalyst = false;
            boolean hasInhibitor = false;

            for (Edge f : v.inEdges()) {
                if (f.getInfo() == EdgeType.Catalyst && edge2count.getInt(f) > 0) {
                    hasCatalyst = true;
                } else if (isAnimateInhibitions() && f.getInfo() == EdgeType.Inhibitor && edge2count.getInt(f) > 0) {
                    hasInhibitor = true;
                }
            }
            // in a CAF, reaction always requires a catalyst and can never run with inhibition
            // in other cases, run at lower rate
            final int reactantThreshold = (hasCatalyst && !hasInhibitor ? 1 : getModel() == Model.MaxCAF ? Integer.MAX_VALUE : getUncatalyzedOrInhibitedThreshold());

            if (e.getInfo() == EdgeType.Reactant) {
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.Reactant && edge2count.getInt(f) < reactantThreshold)
                        return emptyList;
                }
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.Reactant)
                        edge2count.decrement(f, reactantThreshold);
                }
                final ArrayList<Triplet<Edge, Boolean, String>> result = new ArrayList<>();
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.Product)
                        result.add(new Triplet<>(f, false, ((MoleculeType) f.getTarget().getInfo()).getName()));
                }
                return result;
            } else if (e.getInfo() == EdgeType.ReactantReversible) {
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.ReactantReversible) {
                        if (edge2count.getInt(f) < reactantThreshold)
                            return emptyList;
                    }
                }
                for (Edge f : v.inEdges()) {
                    if (f.getInfo() == EdgeType.ReactantReversible)
                        edge2count.decrement(f, reactantThreshold);
                }
                final ArrayList<Triplet<Edge, Boolean, String>> result = new ArrayList<>();
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.ProductReversible)
                        result.add(new Triplet<>(f, false, ((MoleculeType) f.getTarget().getInfo()).getName()));
                }
                return result;
            } else if (e.getInfo() == EdgeType.ProductReversible) {
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.ProductReversible && edge2count.getInt(f) < reactantThreshold)
                        return emptyList;
                }
                for (Edge f : v.outEdges()) {
                    if (f.getInfo() == EdgeType.ProductReversible)
                        edge2count.decrement(f, reactantThreshold);
                }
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
				return new ArrayList<>(Collections.singletonList(new Triplet<>(f, false, buf.toString())));
			}
            return result;
        } else if (v.getInfo() instanceof MoleculeType) {
			for (Edge f : IteratorUtils.randomize(v.adjacentEdges(), random)) {
				if (f.getInfo() == EdgeType.Reactant || f.getInfo() == EdgeType.ReactantReversible || f.getInfo() == EdgeType.Catalyst || (isAnimateInhibitions() && f.getInfo() == EdgeType.Inhibitor)) {
					return new ArrayList<>(Collections.singletonList(new Triplet<>(f, false, ((MoleculeType) f.getSource().getInfo()).getName())));
				} else if (f.getInfo() == EdgeType.ProductReversible) {
					return new ArrayList<>(Collections.singletonList(new Triplet<>(f, true, ((MoleculeType) f.getTarget().getInfo()).getName())));
				}
			}
        }
        return emptyList;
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

    public int getUncatalyzedOrInhibitedThreshold() {
        return uncatalyzedOrInhibitedThreshold.get();
    }

    public IntegerProperty uncatalyzedOrInhibitedThresholdProperty() {
        return uncatalyzedOrInhibitedThreshold;
    }

    public void setUncatalyzedOrInhibitedThreshold(int uncatalyzedOrInhibitedThreshold) {
        this.uncatalyzedOrInhibitedThreshold.set(uncatalyzedOrInhibitedThreshold);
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
