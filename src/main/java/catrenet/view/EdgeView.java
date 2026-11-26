/*
 *  EdgeView.java Copyright (C) 2024 Daniel H. Huson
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

import javafx.beans.InvalidationListener;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import jloda.fx.shapes.CircleShape;
import jloda.fx.util.BasicFX;
import jloda.fx.util.GeometryUtilsFX;
import jloda.fx.util.Icebergs;
import jloda.fx.util.ProgramProperties;
import jloda.graph.Edge;

/**
 * edge view
 * Daniel Huson, 2.2020
 */
public class EdgeView extends Group {
    public enum EdgeStyle {Solid, Dashed, Dotted}

    private final EdgeStyle reactionEdgeStyle = EdgeStyle.valueOf(ProgramProperties.get("reactionEdgeStyle", EdgeStyle.Solid.name()));
    private final EdgeStyle catalystEdgeStyle = EdgeStyle.valueOf(ProgramProperties.get("catalystEdgeStyle", EdgeStyle.Dashed.name()));
    private final EdgeStyle inhibitionEdgeStyle = EdgeStyle.valueOf(ProgramProperties.get("inhibitionEdgeStyle", EdgeStyle.Dashed.name()));

	private final Color reactionColor = ProgramProperties.get("reactionEdgeColor", Color.BLACK);
	private final Color catalystColor = ProgramProperties.get("catalystEdgeColor", Color.GRAY);
	private final Color inhibitionColor = ProgramProperties.get("inhibitionEdgeColor", Color.LIGHTGREY);

    private final int reactionEdgeWidth = ProgramProperties.get("reactionEdgeWidth", 2);
    private final int catalystEdgeWidth = ProgramProperties.get("catalystEdgeWidth", 2);
    private final int inhibitionEdgeWidth = ProgramProperties.get("inhibitionEdgeWidth", 2);

	private final Path path = new Path();

	private EdgeType edgeType;

	private final boolean curved; // if false, the edge is drawn as a straight line unless the user bends it

	private final MoveTo moveToA = new MoveTo();
	private final LineTo lineToB = new LineTo();
	private final QuadCurveTo quadCurveToD = new QuadCurveTo();
	private final LineTo lineToE = new LineTo();

	private final CircleShape circleShape = new CircleShape(3); // the control point of the curve, dragged along with the edge

	private Point2D relativeControl; // the control point relative to the line between the nodes, if the user has rerouted the edge, otherwise null
	private boolean movingControlPoint; // true while the control point is moved programmatically rather than by the user

    private EdgeView() {
        curved = false;
    }

    /**
     * constructor
     *
     * @param curved draw the edge as a curve that bends away from the straight line between its nodes; used to keep
     *               parallel edges apart and to make feedback edges stand out. Otherwise, the edge is drawn straight
     */
    public EdgeView(ReactionGraphView graphView, Edge e, ReadOnlyDoubleProperty aX, ReadOnlyDoubleProperty aY, ReadOnlyDoubleProperty bX, ReadOnlyDoubleProperty bY, EdgeType edgeType, boolean curved) {
		this.edgeType = edgeType;
		this.curved = curved;

        var arrowHead = switch (edgeType) {
            case Association, Catalyst, Reactant, Product -> new Polygon(-6, -4, 6, 0, -6, 4);
            case ReactantReversible, ProductReversible -> new Polygon(-7, 0, 0, 5, 7, 0, 0, -5);
            case Inhibitor -> new Polyline(0, -7, 0, 7);
        };


        // a node has moved: redraw the edge, keeping any rerouting by the user relative to the line between the nodes
        final InvalidationListener nodeListener = v -> {
            final var center = (relativeControl != null ? fromRelative(aX.get(), aY.get(), bX.get(), bY.get(), relativeControl) : null);
            var lineCenter = updatePath(aX.get(), aY.get(), bX.get(), bY.get(), center, moveToA, lineToB, quadCurveToD, lineToE, edgeType, arrowHead, bend(e), curved);
            moveControlPoint(lineCenter != null ? lineCenter : new Point2D(0.5 * (aX.get() + bX.get()), 0.5 * (aY.get() + bY.get())));
        };

        aX.addListener(nodeListener);
        aY.addListener(nodeListener);
        bX.addListener(nodeListener);
        bY.addListener(nodeListener);

        {
            var lineCenter = updatePath(aX.get(), aY.get(), bX.get(), bY.get(), null, moveToA, lineToB, quadCurveToD, lineToE, edgeType, arrowHead, bend(e), curved);
            moveControlPoint(lineCenter != null ? lineCenter : new Point2D(0.5 * (aX.get() + bX.get()), 0.5 * (aY.get() + bY.get())));

            // the control point has moved: redraw the edge through it and, if the user dragged it, remember the rerouting
            final InvalidationListener controlListener = c -> {
                final var center = new Point2D(circleShape.getTranslateX(), circleShape.getTranslateY());
                updatePath(aX.get(), aY.get(), bX.get(), bY.get(), center, moveToA, lineToB, quadCurveToD, lineToE, edgeType, arrowHead, bend(e), curved);
                if (!movingControlPoint)
                    relativeControl = toRelative(aX.get(), aY.get(), bX.get(), bY.get(), center);
            };
            circleShape.translateXProperty().addListener(controlListener);
            circleShape.translateYProperty().addListener(controlListener);
            circleShape.setFill(Color.TRANSPARENT);
            circleShape.setStroke(Color.TRANSPARENT);
        }

		path.getElements().addAll(moveToA, lineToB, quadCurveToD, lineToE);
        path.setStrokeWidth(2);

        graphView.setupMouseInteraction(path, circleShape, null, e);

        switch (edgeType) {
            case Catalyst -> {
                if (getCatalystEdgeStyle() == EdgeStyle.Dashed) {
                    path.getStrokeDashArray().setAll(4.0, 6.0);
                } else if (getCatalystEdgeStyle() == EdgeStyle.Dotted) {
                    path.getStrokeDashArray().setAll(1.0, 5.0);
                }
                path.setStroke(getCatalystColor());
                arrowHead.setFill(getCatalystColor());
                path.setStrokeWidth(getCatalystEdgeWidth());
            }
            case Inhibitor -> {
                if (getInhibitionEdgeStyle() == EdgeStyle.Dashed) {
                    path.getStrokeDashArray().setAll(4.0, 6.0);
                } else if (getInhibitionEdgeStyle() == EdgeStyle.Dotted) {
                    path.getStrokeDashArray().setAll(1.0, 5.0);
                }
                path.setStroke(getInhibitionColor());
                arrowHead.setFill(getInhibitionColor());
                path.setStrokeWidth(getInhibitionEdgeWidth());

            }
            default -> {
                if (getReactionEdgeStyle() == EdgeStyle.Dashed) {
                    path.getStrokeDashArray().setAll(4.0, 6.0);
                } else if (getReactionEdgeStyle() == EdgeStyle.Dotted) {
                    path.getStrokeDashArray().setAll(1.0, 5.0);
                }
                path.setStroke(getReactionColor());
                arrowHead.setFill(getReactionColor());
                path.setStrokeWidth(getReactionEdgeWidth());
            }
        }
        arrowHead.setStroke(arrowHead.getFill());

        if (path.getStroke() instanceof Color color && color.equals(Color.BLACK)) {
            arrowHead.getStyleClass().add("graph-node"); // yes, graph-node
            path.getStyleClass().add("graph-edge");
        }

        if (Icebergs.enabled()) {
            getChildren().add(Icebergs.create(path, true));
        }

        getChildren().addAll(path, arrowHead, circleShape);
    }

    /**
     * update the path representing an edge
     *
     * @return center point
     */
    private static Point2D updatePath(double ax, double ay, double ex, double ey, Point2D center, MoveTo moveToA, LineTo lineToB, QuadCurveTo quadCurveToD, LineTo lineToE, EdgeType edgeType, Shape arrowHead, int bend, boolean curved) {
        var straightSegmentLength = 25.0;
        var liftFactor = 0.2;

        final var distance = GeometryUtilsFX.distance(ax, ay, ex, ey);

        moveToA.setX(ax);
        moveToA.setY(ay);

        lineToE.setX(ex);
        lineToE.setY(ey);

        if (distance <= 2 * straightSegmentLength) {
            lineToB.setX(ax);
            lineToB.setY(ay);

            quadCurveToD.setX(ax);
            quadCurveToD.setY(ay);
            quadCurveToD.setControlX(ax);
            quadCurveToD.setControlY(ay);

            arrowHead.setTranslateX(0.5 * (quadCurveToD.getX() + lineToE.getX()));
            arrowHead.setTranslateY(0.5 * (quadCurveToD.getY() + lineToE.getY()));
        } else {
            var alpha = GeometryUtilsFX.computeAngle(new Point2D(ex - ax, ey - ay));
            var m = new Point2D(0.5 * (ax + ex), 0.5 * (ay + ey));
            if (center == null) {
                if (!curved)
                    center = m; // control point on the line: straight edge
                else // to the left of the edge, if bend is positive, and to its right, if negative
                    center = m.add(-Math.sin(GeometryUtilsFX.deg2rad(alpha)) * bend * liftFactor * distance, Math.cos(GeometryUtilsFX.deg2rad(alpha)) * bend * liftFactor * distance);
            }

            var beta = GeometryUtilsFX.computeAngle(center.subtract(ax, ay));

            var b = new Point2D(ax + straightSegmentLength * Math.cos(GeometryUtilsFX.deg2rad(beta)), ay + straightSegmentLength * Math.sin(GeometryUtilsFX.deg2rad(beta)));

            lineToB.setX(b.getX());
            lineToB.setY(b.getY());

            var delta = GeometryUtilsFX.computeAngle(center.subtract(ex, ey));
            var d = new Point2D(ex + straightSegmentLength * Math.cos(GeometryUtilsFX.deg2rad(delta)), ey + straightSegmentLength * Math.sin(GeometryUtilsFX.deg2rad(delta)));

            quadCurveToD.setX(d.getX());
            quadCurveToD.setY(d.getY());
            quadCurveToD.setControlX(center.getX());
            quadCurveToD.setControlY(center.getY());

            arrowHead.setTranslateX(0.75 * d.getX() + 0.25 * lineToE.getX());
            arrowHead.setTranslateY(0.75 * d.getY() + 0.25 * lineToE.getY());
        }
        if (edgeType == EdgeType.Inhibitor) {
            lineToE.setX(arrowHead.getTranslateX());
            lineToE.setY(arrowHead.getTranslateY());
        }

        var angle = GeometryUtilsFX.computeAngle(new Point2D(lineToE.getX() - quadCurveToD.getX(), lineToE.getY() - quadCurveToD.getY()));
        arrowHead.setRotationAxis(new Point3D(0, 0, 1));
        arrowHead.setRotate(angle);
        return center;
	}

	/**
	 * moves the control point programmatically, which does not count as a rerouting by the user
	 */
	private void moveControlPoint(Point2D center) {
		movingControlPoint = true;
		try {
			circleShape.setTranslateX(center.getX());
			circleShape.setTranslateY(center.getY());
		} finally {
			movingControlPoint = false;
		}
	}

	/**
	 * expresses a point in coordinates relative to the line from a to b: the position along the line and the offset
	 * perpendicular to it, both as fractions of the length of the line, so that the point moves, turns and scales
	 * with the line
	 */
	private static Point2D toRelative(double ax, double ay, double bx, double by, Point2D point) {
		final var dx = bx - ax;
		final var dy = by - ay;
		final var lengthSquared = dx * dx + dy * dy;
		if (lengthSquared < 1e-8)
			return new Point2D(0.5, 0);
		final var wx = point.getX() - ax;
		final var wy = point.getY() - ay;
		return new Point2D((wx * dx + wy * dy) / lengthSquared, (wy * dx - wx * dy) / lengthSquared);
	}

	/**
	 * the point with the given coordinates relative to the line from a to b
	 */
	private static Point2D fromRelative(double ax, double ay, double bx, double by, Point2D relative) {
		final var dx = bx - ax;
		final var dy = by - ay;
		return new Point2D(ax + relative.getX() * dx - relative.getY() * dy, ay + relative.getX() * dy + relative.getY() * dx);
	}

	/**
	 * has the user rerouted this edge by dragging it?
	 */
	public boolean isRerouted() {
		return relativeControl != null;
	}

	public EdgeType getEdgeType() {
		return edgeType;
	}

	public boolean isCurved() {
		return curved;
	}

	/**
	 * is there another edge between the same two nodes, in either direction?
	 *
	 * @return true, if a parallel or antiparallel edge exists
	 */
	public static boolean hasParallelEdge(Edge edge) {
		for (var f : edge.getSource().adjacentEdges()) {
			if (f != edge && f.getOpposite(edge.getSource()) == edge.getTarget())
				return true;
		}
		return false;
	}

	public double getControlX() {
		return quadCurveToD.getControlX();
	}

	public double getControlY() {
		return quadCurveToD.getControlY();
	}

	public Path getPath() {
		return path;
    }

    /**
     * is this edge the second of two edges that both connect the same two nodes?
     * (If so, will flip its bend)
     *
     * @return true, if second of two edges
     */
    /**
     * determines to which side, and how far, an edge bends away from the straight line between its nodes, so that
     * all edges between the same two nodes are drawn apart. Seen in the direction of the edge, a positive value
     * bends it to the left and a negative one to the right. With one or two edges between the two nodes, the result
     * is 1 or -1. A third and fourth edge are bent twice as far, and so on
     *
     * @return the bend
     */
    public static int bend(Edge edge) {
        var before = 0; // other edges between the same two nodes that come before this one
        var others = 0;
        for (Edge f : edge.getSource().adjacentEdges()) {
            if (f != edge && f.getOpposite(edge.getSource()) == edge.getTarget()) {
                others++;
                if (f.getId() < edge.getId())
                    before++;
            }
        }
        if (others <= 1)
            return isSecondOfTwoEdges(edge) ? -1 : 1;
        // sides and distances are assigned in the order of the edges: 1, -1, 2, -2, ... These are seen from the node with
        // the smaller id, so that edges that run in opposite directions do not end up on the same side
        final var value = (before % 2 == 0 ? 1 : -1) * (before / 2 + 1);
        return edge.getSource().getId() < edge.getTarget().getId() ? value : -value;
    }

    public static boolean isSecondOfTwoEdges(Edge edge) {
        for (Edge f : edge.getSource().adjacentEdges()) {
            if (f.getTarget() == edge.getTarget() && edge.getId() > f.getId())
                return true;
        }
        return false;
    }

    public EdgeStyle getReactionEdgeStyle() {
        return reactionEdgeStyle;
    }

    public EdgeStyle getCatalystEdgeStyle() {
        return catalystEdgeStyle;
    }

    public EdgeStyle getInhibitionEdgeStyle() {
        return inhibitionEdgeStyle;
    }

    public Color getReactionColor() {
        return reactionColor;
    }

    public Color getCatalystColor() {
        return catalystColor;
    }

    public Color getInhibitionColor() {
        return inhibitionColor;
    }

    public int getReactionEdgeWidth() {
        return reactionEdgeWidth;
    }

    public int getCatalystEdgeWidth() {
        return catalystEdgeWidth;
    }

    public int getInhibitionEdgeWidth() {
        return inhibitionEdgeWidth;
    }

    public static EdgeView createNullEdgeView() {
        return new EdgeView();
    }

    public boolean intersectsInScene(Bounds sceneBounds) {
        for (var part : BasicFX.getAllRecursively(this, Shape.class)) {
            var bounds = part.sceneToLocal(sceneBounds);
            if (part.intersects(bounds))
                return true;
        }
        return false;
    }
}
