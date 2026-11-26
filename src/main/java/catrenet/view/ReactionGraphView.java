/*
 *  ReactionGraphView.java Copyright (C) 2024 Daniel H. Huson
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

import catrenet.algorithm.Stratification;
import catrenet.model.MoleculeType;
import catrenet.model.Reaction;
import catrenet.model.ReactionSystem;
import catrenet.window.Document;
import catrenet.window.MainWindowController;
import catrenet.window.Messages;
import javafx.beans.property.*;
import javafx.collections.ListChangeListener;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Shape;
import javafx.scene.text.Font;
import jloda.fx.control.ItemSelectionModel;
import jloda.fx.control.RichTextLabel;
import jloda.fx.util.*;
import jloda.fx.window.NotificationManager;
import jloda.graph.*;
import jloda.graph.algorithms.ConnectedComponents;
import jloda.graph.fmm.FastMultiLayerMethodOptions;
import jloda.util.APoint2D;
import jloda.util.CollectionUtils;
import jloda.util.IteratorUtils;

import java.io.PrintStream;
import java.util.*;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import static catrenet.io.ModelIO.FORMAL_FOOD;

/**
 * maintains the visualization of a model
 * Daniel Huson, 7.2019
 */
public class ReactionGraphView {
	private final static ObjectProperty<Font> font = new SimpleObjectProperty<>(Font.font("Helvetica", 12));

	public enum Type {fullNetwork, associationNetwork, reactantAssociationNetwork, reactionDependencyNetwork, moleculeDependencyNetwork, reactionStratificationNetwork, reactionRequiredMoleculesStratificationNetwork, reactionAllMoleculesStratificationNetwork, reactionPrecendenceNetwork}

	public enum LayoutType {ForceDirected, Layered}

	private final ObjectProperty<Type> graphType = new SimpleObjectProperty<>();

	private final ObjectProperty<LayoutType> layoutType = new SimpleObjectProperty<>(this, "layoutType", LayoutType.ForceDirected);

	private final Graph reactionGraph = new Graph();
	private final NodeSet foodNodes = new NodeSet(reactionGraph);
	private final NodeArray<NodeView> node2view = new NodeArray<>(reactionGraph);
	private final EdgeArray<EdgeView> edge2view = new EdgeArray<>(reactionGraph);

	private final ItemSelectionModel<Node> nodeSelection = new ItemSelectionModel<>();
	private final ItemSelectionModel<Edge> edgeSelection = new ItemSelectionModel<>();

	private final ObjectProperty<Color> inhibitionEdgeColor = new SimpleObjectProperty<>(this, "inhibitionEdgeColor", Color.LIGHTGREY);

	private final BooleanProperty suppressFormalFood = new SimpleBooleanProperty(this, "suppressFormalFood", false);

	private final BooleanProperty suppressCatalystEdges = new SimpleBooleanProperty(this, "suppressCatalystEdges", false);
	private final BooleanProperty useMultiCopyFoodNodes = new SimpleBooleanProperty(this, "useMultiCopyFoodNodes", false);

	private final IntegerProperty embeddingIterations = new SimpleIntegerProperty(this, "embeddingIterations", new FastMultiLayerMethodOptions().getFixedIterations());

	private final DoubleProperty catalystEdgeLengthFactor = new SimpleDoubleProperty(this, "catalystEdgeLengthFactor", 2.0);
	private final BooleanProperty scaleEdgeLengthsByDegree = new SimpleBooleanProperty(this, "scaleEdgeLengthsByDegree", true);

	private NodeArray<Integer> nodeLevels; // levels of nodes in a layered layout, null otherwise

	private final MainWindowController controller;

	private final BooleanProperty empty = new SimpleBooleanProperty(true);

	private final StringProperty nodeLabelStyle = new SimpleStringProperty("");

	public static class AndNode {
	}

	private final Document document;

	private final ReactionSystem reactionSystem;

	private final Group world;

	private final MoleculeFlowAnimation moleculeFlowAnimation;

	private final PrintStream logStream;

	private Runnable beforeUpdate;

	private AService<NodeArray<APoint2D<?>>> layoutService; // computes the layout of the network that is being set up
	private int layoutGeneration = 0; // tells an outdated layout computation from the current one

	/**
	 * construct a graph view for the given system
	 */
	public ReactionGraphView(Document document, MainWindowController controller, PrintStream logStream) {
		this.document = document;
		this.reactionSystem = document.getInputReactionSystem();
		this.controller = controller;
		this.world = new Group();
		this.logStream = logStream;

		nodeSelection.getSelectedItems().addListener((ListChangeListener<Node>) (e) -> {
			while (e.next()) {
				for (Node v : e.getAddedSubList()) {
					final NodeView nv = node2view.get(v);
					if (nv != null) {
						nv.getLabel().setEffect(SelectionEffectBlue.getInstance());
						nv.getShape().setEffect(SelectionEffectBlue.getInstance());
					}
				}
				for (Node v : e.getRemoved()) {
					final NodeView nv = node2view.get(v);
					if (nv != null) {
						nv.getLabel().setEffect(null);
						nv.getShape().setEffect(null);
					}
				}
			}
		});

		edgeSelection.getSelectedItems().addListener((ListChangeListener<Edge>) c -> {
			while (c.next()) {
				for (Edge e : c.getAddedSubList()) {
					final Group group = edge2view.get(e);
					if (group != null) {
						for (javafx.scene.Node node : group.getChildren())
							node.setEffect(SelectionEffectBlue.getInstance());
					}
				}
				for (Edge e : c.getRemoved()) {
					final Group group = edge2view.get(e);
					if (group != null) {
						for (javafx.scene.Node node : group.getChildren())
							node.setEffect(null);
					}
				}
			}
		});

		inhibitionEdgeColor.addListener((c, o, n) -> {
			for (Edge e : reactionGraph.edges()) {
				if (e.getInfo() == EdgeType.Inhibitor) {
					for (javafx.scene.Node node : edge2view.get(e).getChildren()) {
						if (node instanceof Path || node instanceof Polyline)
							((Shape) node).setStroke(n);
					}
				}
			}
		});

		nodeLabelStyle.addListener((c, o, n) -> {

			for (Node v : reactionGraph.nodes()) {
				node2view.get(v).getLabel().setStyle(n);
			}
		});

		moleculeFlowAnimation = new MoleculeFlowAnimation(document, reactionGraph, foodNodes, edge2view, world);
		moleculeFlowAnimation.setMessageConsumer(logStream::println);
		moleculeFlowAnimation.setNodeOpacitySetter((v, opacity) -> {
			final var nodeView = node2view.get(v);
			if (nodeView != null) {
				nodeView.getShape().setOpacity(opacity);
				nodeView.getLabel().setOpacity(opacity);
			}
		});

		moleculeFlowAnimation.animateInhibitionsProperty().addListener((c, o, n) -> inhibitionEdgeColor.set(n ? Color.BLACK : Color.LIGHTGREY));

		ProgramProperties.track(catalystEdgeLengthFactor, 2.0);
		ProgramProperties.track(scaleEdgeLengthsByDegree, true);
		layoutType.addListener(c -> update());

		graphType.addListener(c -> update());
		catalystEdgeLengthFactor.addListener(c -> update());
		embeddingIterations.addListener(c -> {
			if (!isEmpty())
				update();
		});
		scaleEdgeLengthsByDegree.addListener(c -> update());
		suppressFormalFood.addListener(c -> update());
		suppressCatalystEdges.addListener(c -> update());
		useMultiCopyFoodNodes.addListener(c -> update());
	}

	/**
	 * sets what to run before the network is computed, such as bringing the reaction system up to date
	 */
	public void setBeforeUpdate(Runnable beforeUpdate) {
		this.beforeUpdate = beforeUpdate;
	}

	/**
	 * apply the visualization
	 */
	public void update() {
		if (beforeUpdate != null)
			beforeUpdate.run();

		clear(); // also cancels a layout computation that is still running
		final var generation = layoutGeneration;

		//System.err.println("Updating network");
		final Map<MoleculeType, Node> molecule2node = new HashMap<>();

		if (getGraphType() != null) {
			switch (getGraphType()) {
				case associationNetwork -> SetupAssocationGraph.apply(reactionGraph, reactionSystem, true);
				case reactantAssociationNetwork -> SetupAssocationGraph.apply(reactionGraph, reactionSystem, false);
				case reactionDependencyNetwork -> {
					reactionGraph.clear();
					if (document.getReactionDependencyNetwork() != null)
						reactionGraph.copy(document.getReactionDependencyNetwork());
				}
				case moleculeDependencyNetwork -> {
					reactionGraph.clear();
					if (document.getMoleculeDependencyNetwork() != null)
						reactionGraph.copy(document.getMoleculeDependencyNetwork());
				}

				case fullNetwork -> {
					reactionGraph.clear();
					SetupFullGraph.apply(reactionGraph, reactionSystem, foodNodes, molecule2node, isSuppressCatalystEdges(), isUseMultiCopyFoodNodes());
					if (isSuppressFormalFood()) { // all of its nodes: there are several, if multi-copy food nodes are used
						for (var v : reactionGraph.nodeStream().filter(v -> v.getInfo() instanceof MoleculeType moleculeType && moleculeType.equals(FORMAL_FOOD)).toList()) {
							foodNodes.remove(v);
							reactionGraph.deleteNode(v);
						}
					}
				}
				case reactionPrecendenceNetwork -> SetupPrecedenceReactionNetwork.apply(reactionGraph, reactionSystem);
				case reactionStratificationNetwork ->
						Stratification.setupStratificationGraph(reactionGraph, reactionSystem, Stratification.StratificationDetails.ReactionsOnly);
				case reactionRequiredMoleculesStratificationNetwork ->
						Stratification.setupStratificationGraph(reactionGraph, reactionSystem, Stratification.StratificationDetails.ReactionsRequiredMolecules);
				case reactionAllMoleculesStratificationNetwork ->
						Stratification.setupStratificationGraph(reactionGraph, reactionSystem, Stratification.StratificationDetails.ReactionsAllMolecules);
			}
		}

		if (reactionGraph.getNumberOfNodes() == 0)
			return; // nothing to lay out

		final var numberOfConnectedComponts = ConnectedComponents.count(reactionGraph);
		if (numberOfConnectedComponts > 1)
			logStream.printf("Reaction network has %d connected components%n", numberOfConnectedComponts);

		final var service = new AService<NodeArray<APoint2D<?>>>(controller.getBottomFlowPane());
		layoutService = service;

		final var result = new NodeArray<APoint2D<?>>(reactionGraph);

		// desired edge lengths for the force-directed layout: catalyst and inhibitor edges are made longer, so that the
		// layout is driven by the reactant and product edges, and edges at hubs are made longer, so that the many
		// neighbors of a hub have room
		final ToDoubleFunction<Edge> edgeLength = e -> {
			var length = 1.0;
			if (e.getInfo() == EdgeType.Catalyst || e.getInfo() == EdgeType.Inhibitor)
				length *= getCatalystEdgeLengthFactor();
			if (isScaleEdgeLengthsByDegree())
				length *= Math.min(10.0, Math.max(1.0, (e.getSource().getDegree() + e.getTarget().getDegree()) / 12.0));
			return length;
		};

		// horizontal space required by a node in the layered layout, including its label
		final ToDoubleFunction<Node> nodeWidth = v -> {
			final String label;
			if (v.getInfo() instanceof Reaction reaction)
				label = document.getDisplayLabel(reaction.getName());
			else if (v.getInfo() instanceof MoleculeType molecule)
				label = document.getDisplayLabel(molecule.getName());
			else
				label = "&";
			return 12 + 0.6 * getFont().getSize() * label.length();
		};

		if (getLayoutType() == LayoutType.Layered)
			service.setCallable(() -> {
				var levels = new NodeArray<Integer>(reactionGraph);
				LayeredLayout.apply(reactionGraph, reactionSystem, nodeWidth, 80, 100, 6000, levels, (v, p) -> result.put(v, new APoint2D<>(p.getX(), p.getY(), v)));
				if (generation == layoutGeneration)
					nodeLevels = levels;
				return result;
			});
		else
			service.setCallable(() -> {
				final var minLineWidth = Math.max(600, controller.getNetworkScrollPane().getViewportBounds().getWidth() - 100);
				final var options = new FastMultiLayerMethodOptions();
				options.setFixedIterations(getEmbeddingIterations());
				// each connected component is laid out at the same scale, whether the network is connected or not
				ComponentsLayout.apply(options, reactionGraph, edgeLength, minLineWidth, 80, 80, (v, p) -> result.put(v, new APoint2D<>(p.getX(), p.getY(), v)));
				return result;
			});

		service.setOnRunning(e -> service.getProgressListener().setTasks("Network layout", ""));
		// a layout computation that has been replaced by a later one reads a network that no longer exists: whatever it
		// reports is ignored
		service.setOnFailed(e -> {
			if (generation == layoutGeneration)
				Messages.error(controller, logStream, "Network layout failed: " + service.getException().getMessage());
		});
		service.setOnCancelled(e -> {
			if (generation == layoutGeneration) {
				NotificationManager.showWarning("Network layout CANCELED");
				if (!result.isEmpty()) // use what ever has been produced
					world.getChildren().setAll(setupGraphView(reactionSystem, reactionGraph, node2view, edge2view, service.getValue()));
			}
		});
		service.setOnSucceeded((e) -> {
			if (generation == layoutGeneration) {
				world.getChildren().setAll(setupGraphView(reactionSystem, reactionGraph, node2view, edge2view, service.getValue()));
				empty.set(reactionGraph.getNumberOfNodes() == 0);
				ImproveLabelLayout.apply(this);
			}
		});
		service.start();
	}

	public void clear() {
		layoutGeneration++;
		if (layoutService != null) {
			layoutService.cancel();
			layoutService = null;
		}
		moleculeFlowAnimation.setPlaying(false);
		empty.set(true);
		foodNodes.clear();
		nodeSelection.clearSelection();
		edgeSelection.clearSelection();
		reactionGraph.clear();
		nodeLevels = null;
		world.getChildren().clear();
	}

	public Group getWorld() {
		return world;
	}

	public Graph getReactionGraph() {
		return reactionGraph;
	}

	public ItemSelectionModel<Node> getNodeSelection() {
		return nodeSelection;
	}

	public ItemSelectionModel<Edge> getEdgeSelection() {
		return edgeSelection;
	}

	/**
	 * set up the graph view
	 *
	 * @return graph view
	 */
	private Collection<? extends javafx.scene.Node> setupGraphView(ReactionSystem reactionSystem, Graph graph, NodeArray<NodeView> node2view, EdgeArray<EdgeView> edge2view, NodeArray<APoint2D<?>> coordinates) {
		final Group spacers = new Group();
		final Group nodes = new Group();
		final Group edges = new Group();
		final Group labels = new Group();

		graph.nodeStream().forEach(v -> {
			var point = coordinates.getOrDefault(v, new APoint2D<>(0, 0));
			final var nv = new NodeView(this, reactionSystem.getFoods(), v, point.getX(), point.getY());
			nv.getLabel().setStyle(getNodeLabelStyle());
			node2view.put(v, nv);
			nodes.getChildren().add(nv.getShape());
			if (Icebergs.enabled()) {
				nodes.getChildren().add(Icebergs.create(nv.getShape(), true));
			}
			labels.getChildren().add(nv.getLabel());
		});

		for (var edge : graph.edges()) {
			final var edgeType = (EdgeType) edge.getInfo();

			final var sourceShape = node2view.get(edge.getSource()).getShape();
			final var targetShape = node2view.get(edge.getTarget()).getShape();

			final var curved = EdgeView.hasParallelEdge(edge) || isFeedbackEdge(edge);
			final var edgeView = new EdgeView(this, edge, sourceShape.translateXProperty(), sourceShape.translateYProperty(), targetShape.translateXProperty(), targetShape.translateYProperty(), edgeType, curved);

			edges.getChildren().add(edgeView);
			edge2view.put(edge, edgeView);
		}

		return Arrays.asList(spacers, edges, nodes, labels);
	}

	/**
	 * setup mouse interaction
	 */
	public void setupMouseInteraction(javafx.scene.Node mouseTarget, javafx.scene.Node nodeToMove, Node v, Edge e) {
		mouseTarget.setCursor(Cursor.CROSSHAIR);

		final var mouseDown = new double[2];
		final var moved = new boolean[]{false};

		mouseTarget.setOnMousePressed(c -> {
			mouseDown[0] = c.getSceneX();
			mouseDown[1] = c.getSceneY();
			moved[0] = false;
			c.consume();
		});

		mouseTarget.setOnMouseDragged(c -> {
			final var mouseX = c.getSceneX();
			final var mouseY = c.getSceneY();
			final var dx = mouseX - mouseDown[0];
			final var dy = mouseY - mouseDown[1];

			if (v != null && !nodeToMove.translateXProperty().isBound()) {
				// dragging a node's body: move whole nodes, driven by the selection
				if (nodeSelection.isSelected(v)) {
					// this node is part of the selection: move all selected nodes
					for (var w : nodeSelection.getSelectedItems())
						node2view.get(w).translate(dx, dy);
				} else if (nodeSelection.getSelectedItems().isEmpty()) {
					// nothing is selected: move only the node that was grabbed
					node2view.get(v).translate(dx, dy);
				}
				// otherwise other nodes are selected but not this one: grabbing it moves nothing
			} else if (v != null) {
				// dragging a node's label: move labels only if this label's node is selected,
				// and then move the labels of all selected nodes together
				if (nodeSelection.isSelected(v)) {
					for (var w : nodeSelection.getSelectedItems())
						moveViewNode(node2view.get(w).getLabel(), dx, dy);
				}
				// otherwise the label's node is not selected: grabbing it moves nothing
			} else {
				// an edge control point (no associated node): move just the grabbed item
				moveViewNode(nodeToMove, dx, dy);
			}

			mouseDown[0] = c.getSceneX();
			mouseDown[1] = c.getSceneY();
			moved[0] = true;

			c.consume();
		});

		mouseTarget.setOnMouseReleased(c -> {
			if (!moved[0] && (v != null || e != null)) {
				if ((!ProgramProperties.isDesktop() || !c.isShiftDown()) && isUseMultiCopyFoodNodes() && v != null && foodNodes.contains(v)) {
					var sameFood = foodNodes.stream().filter(f -> f.getInfo() == v.getInfo()).toList();
					var onlySameFoodSelected = (edgeSelection.isEmpty() && CollectionUtils.equalsAsSets(sameFood, nodeSelection.getSelectedItems()));
					nodeSelection.clearSelection();
					edgeSelection.clearSelection();
					if (onlySameFoodSelected) {
						nodeSelection.select(v); // this deselects all other selected items
					} else {
						nodeSelection.selectItems(sameFood); // select all items
					}
					return;
				}
				if (ProgramProperties.isDesktop() && !c.isShiftDown()) {
					nodeSelection.clearSelection();
					edgeSelection.clearSelection();
					if (v != null) {
						nodeSelection.select(v);
					}
					if (e != null)
						edgeSelection.select(e);
				} else {
					if (v != null) {
						if (nodeSelection.isSelected(v))
							nodeSelection.clearSelection(v);
						else
							nodeSelection.select(v);
					}
					if (e != null) {
						if (edgeSelection.isSelected(e))
							edgeSelection.clearSelection(e);
						else
							edgeSelection.select(e);
					}
				}
			}
		});

		if (ProgramProperties.isDesktop()) {
			mouseTarget.setOnMouseClicked(c -> {
				if (c.getClickCount() == 2) {
					if (v != null) {
						nodeSelection.selectItems(IteratorUtils.asList(v.adjacentNodes()));
						edgeSelection.selectItems(IteratorUtils.asList(v.adjacentEdges()));
					}
				} else if (c.getClickCount() == 3 && (v != null || e != null)) {
					final var nodes = new NodeSet(reactionGraph);
					ConnectedComponents.collect(v != null ? v : e.getSource(), nodes); // v is null, if an edge was clicked
					nodeSelection.selectItems(nodes);
					final var edges = new EdgeSet(reactionGraph);
					for (var p : nodes) {
						for (var f : p.adjacentEdges()) {
							if (nodes.contains(f.getOpposite(p)))
								edges.add(f);
						}
					}
					edgeSelection.selectItems(edges);
				}
			});
		}
	}

	/**
	 * shift a view node (a shape, label or edge control point) by the given delta,
	 * using its layout coordinates when its translate is bound (as it is for labels)
	 */
	private static void moveViewNode(javafx.scene.Node node, double dx, double dy) {
		if (node.translateXProperty().isBound())
			node.setLayoutX(node.getLayoutX() + dx);
		else
			node.setTranslateX(node.getTranslateX() + dx);
		if (node.translateYProperty().isBound())
			node.setLayoutY(node.getLayoutY() + dy);
		else
			node.setTranslateY(node.getTranslateY() + dy);
	}

	/**
	 * in a layered layout, does this edge point back to the same or an earlier level?
	 *
	 * @return true, if layered layout and edge is a feedback edge
	 */
	public boolean isFeedbackEdge(Edge e) {
		if (nodeLevels == null)
			return false;
		var sourceLevel = nodeLevels.get(e.getSource());
		var targetLevel = nodeLevels.get(e.getTarget());
		return sourceLevel != null && targetLevel != null && sourceLevel >= targetLevel;
	}

	public MoleculeFlowAnimation getMoleculeFlowAnimation() {
		return moleculeFlowAnimation;
	}

	public double getCatalystEdgeLengthFactor() {
		return catalystEdgeLengthFactor.get();
	}

	public DoubleProperty catalystEdgeLengthFactorProperty() {
		return catalystEdgeLengthFactor;
	}

	public void setCatalystEdgeLengthFactor(double catalystEdgeLengthFactor) {
		this.catalystEdgeLengthFactor.set(catalystEdgeLengthFactor);
	}

	public boolean isScaleEdgeLengthsByDegree() {
		return scaleEdgeLengthsByDegree.get();
	}

	public BooleanProperty scaleEdgeLengthsByDegreeProperty() {
		return scaleEdgeLengthsByDegree;
	}

	public void setScaleEdgeLengthsByDegree(boolean scaleEdgeLengthsByDegree) {
		this.scaleEdgeLengthsByDegree.set(scaleEdgeLengthsByDegree);
	}

	public Color getInhibitionEdgeColor() {
		return inhibitionEdgeColor.get();
	}

	public ObjectProperty<Color> inhibitionEdgeColorProperty() {
		return inhibitionEdgeColor;
	}

	public void setInhibitionEdgeColor(Color inhibitionEdgeColor) {
		this.inhibitionEdgeColor.set(inhibitionEdgeColor);
	}

	/**
	 * find a path in a group
	 *
	 * @return path, if found
	 */
	static Path getPath(Group group) {
		for (javafx.scene.Node child : group.getChildren()) {
			if (child instanceof Path path)
				return path;
		}
		return null;
	}

	public static Font getFont() {
		return font.get();
	}

	public static ObjectProperty<Font> fontProperty() {
		return font;
	}

	public static void setFont(Font font) {
		ReactionGraphView.font.set(font);
	}

	public Shape getShape(Node v) {
		return node2view.get(v).getShape();
	}

	public RichTextLabel getLabel(Node v) {
		return node2view.get(v).getLabel();
	}

	/**
	 * gets the text of the label of a node as plain text. The text of the label itself also contains its font and size
	 */
	public String getLabelText(Node v) {
		final var nodeView = node2view.get(v);
		return nodeView != null ? nodeView.getLabelText() : "";
	}

	/**
	 * sets the text of the label of a node
	 */
	public void setLabelText(Node v, String text) {
		final var nodeView = node2view.get(v);
		if (nodeView != null)
			nodeView.setLabelText(text);
	}

	public String getNodeLabelStyle() {
		return nodeLabelStyle.get();
	}

	public StringProperty nodeLabelStyleProperty() {
		return nodeLabelStyle;
	}

	public void setNodeLabelStyle(String nodeLabelStyle) {
		this.nodeLabelStyle.set(nodeLabelStyle);
	}

	public Rectangle2D getBBox() {
		var minX = Double.MAX_VALUE;
		var minY = Double.MAX_VALUE;
		var maxX = -Double.MAX_VALUE;
		var maxY = -Double.MAX_VALUE;

		for (Node v : reactionGraph.nodes()) {
			final var shape = node2view.get(v).getShape();
			minX = Math.min(minX, shape.getTranslateX());
			minY = Math.min(minY, shape.getTranslateY());
			maxX = Math.max(maxX, shape.getTranslateX());
			maxY = Math.max(maxY, shape.getTranslateY());
		}
		return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
	}

	public boolean isEmpty() {
		return empty.get();
	}

	public ReadOnlyBooleanProperty emptyProperty() {
		return empty;
	}

	public boolean isSuppressFormalFood() {
		return suppressFormalFood.get();
	}

	public BooleanProperty suppressFormalFoodProperty() {
		return suppressFormalFood;
	}

	public void setSuppressFormalFood(boolean suppressFormalFood) {
		this.suppressFormalFood.set(suppressFormalFood);
	}

	public boolean isSuppressCatalystEdges() {
		return suppressCatalystEdges.get();
	}

	public BooleanProperty suppressCatalystEdgesProperty() {
		return suppressCatalystEdges;
	}

	public void setSuppressCatalystEdges(boolean suppressCatalystEdges) {
		this.suppressCatalystEdges.set(suppressCatalystEdges);
	}

	public boolean isUseMultiCopyFoodNodes() {
		return useMultiCopyFoodNodes.get();
	}

	public BooleanProperty useMultiCopyFoodNodesProperty() {
		return useMultiCopyFoodNodes;
	}

	public void setUseMultiCopyFoodNodes(boolean useMultiCopyFoodNodes) {
		this.useMultiCopyFoodNodes.set(useMultiCopyFoodNodes);
	}

	public Collection<String> getSelectedLabels() {
		return getNodeSelection().getSelectedItems().stream().map(this::getLabelText).filter(s -> !s.isEmpty()).collect(Collectors.toList());
	}

	public int getEmbeddingIterations() {
		return embeddingIterations.get();
	}

	public IntegerProperty embeddingIterationsProperty() {
		return embeddingIterations;
	}

	public void setEmbeddingIterations(int embeddingIterations) {
		this.embeddingIterations.set(embeddingIterations);
	}

	public LayoutType getLayoutType() {
		return layoutType.get();
	}

	public ObjectProperty<LayoutType> layoutTypeProperty() {
		return layoutType;
	}

	public void setLayoutType(LayoutType layoutType) {
		this.layoutType.set(layoutType);
	}

	public NodeArray<Integer> getNodeLevels() {
		return nodeLevels;
	}

	public Type getGraphType() {
		return graphType.get();
	}

	public ObjectProperty<Type> graphTypeProperty() {
		return graphType;
	}

	public void setGraphType(Type graphType) {
		this.graphType.set(graphType);
	}

	public NodeArray<NodeView> getNode2view() {
		return node2view;
	}

	public EdgeArray<EdgeView> getEdge2view() {
		return edge2view;
	}

	public Document getDocument() {
		return document;
	}

	public void setFontSize(double size) {
		for (var label : BasicFX.getAllRecursively(world, RichTextLabel.class)) {
			label.setFontSize(size);
		}
	}

}
