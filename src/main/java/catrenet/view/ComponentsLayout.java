/*
 *  ComponentsLayout.java Copyright (C) 2026 Daniel H. Huson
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

import jloda.graph.Edge;
import jloda.graph.Graph;
import jloda.graph.Node;
import jloda.graph.NodeArray;
import jloda.graph.fmm.FastMultiLayerMethodLayout;
import jloda.graph.fmm.FastMultiLayerMethodOptions;
import jloda.graph.fmm.MultiComponents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

/**
 * force-directed layout of a graph that may consist of several connected components. Each component is laid out on its
 * own, and the components are then placed next to each other, in rows, all at the scale at which the layout was
 * computed: an edge of length 1 is about 100 units long, whether the graph is connected or not.
 * <p>
 * jloda's MultiComponents, which was used before, rescales a graph of several components so that its largest component
 * is as wide as the window. That enlarges small networks and squeezes large ones as soon as there is a second
 * component. It also places the two nodes of a component of two nodes one unit apart, on top of each other.
 */
public class ComponentsLayout {
	/**
	 * a point
	 */
	private record Point(double x, double y) implements FastMultiLayerMethodLayout.Point {
		@Override
		public double getX() {
			return x;
		}

		@Override
		public double getY() {
			return y;
		}
	}

	/**
	 * the layout of one component
	 */
	private record ComponentLayout(Map<Node, Point> points, double minX, double minY, double width, double height) {
	}

	/**
	 * compute the layout
	 *
	 * @param options      the options of the force-directed layout, or null, for the defaults
	 * @param graph        the graph
	 * @param edgeLength   the desired length of an edge, relative to the unit length
	 * @param minLineWidth the components are placed in rows that are at least this wide, and as wide as the widest component
	 * @param hGap         horizontal gap between components
	 * @param vGap         vertical gap between rows of components
	 * @param result       is given the coordinates of each node of the graph
	 */
	public static void apply(FastMultiLayerMethodOptions options, Graph graph, ToDoubleFunction<Edge> edgeLength, double minLineWidth, double hGap, double vGap,
							 BiConsumer<Node, FastMultiLayerMethodLayout.Point> result) throws Exception {
		if (options == null)
			options = new FastMultiLayerMethodOptions();

		// the components are copies. Their nodes and edges have the same info as the original ones, and each node has all of
		// its edges, so edge lengths that depend on the type of an edge or on the degree of its nodes come out the same
		final NodeArray<Node> src2tar = graph.newNodeArray();
		final var components = graph.extractAllConnectedComponents(src2tar);
		final var tar2src = new HashMap<Node, Node>();
		for (var v : graph.nodes()) {
			tar2src.put(src2tar.get(v), v);
		}

		final var layouts = new ArrayList<ComponentLayout>();
		for (var component : components) {
			final var points = new HashMap<Node, Point>();
			if (component.getNumberOfNodes() == 1) {
				points.put(component.getFirstNode(), new Point(0, 0));
			} else if (component.getNumberOfNodes() == 2) { // the two nodes are placed as far apart as their edges ask for
				final var length = component.edgeStream().mapToDouble(edgeLength).average().orElse(1.0);
				points.put(component.getFirstNode(), new Point(0, 0));
				points.put(component.getLastNode(), new Point(options.getUnitEdgeLength() * length, 0));
			} else if (component.getNumberOfNodes() > 2) {
				// the component is connected, so this computes its layout without rescaling it. It also takes care of parallel edges
				MultiComponents.apply(options, 0, 0, 0, 0, component, edgeLength, (v, p) -> points.put(v, new Point(p.getX(), p.getY())));
			}
			if (!points.isEmpty()) {
				final var minX = points.values().stream().mapToDouble(Point::getX).min().orElse(0);
				final var maxX = points.values().stream().mapToDouble(Point::getX).max().orElse(0);
				final var minY = points.values().stream().mapToDouble(Point::getY).min().orElse(0);
				final var maxY = points.values().stream().mapToDouble(Point::getY).max().orElse(0);
				layouts.add(new ComponentLayout(points, minX, minY, maxX - minX, maxY - minY));
			}
		}

		// largest components first
		layouts.sort((a, b) -> {
			final var byArea = Double.compare(b.width() * b.height(), a.width() * a.height());
			return byArea != 0 ? byArea : Double.compare(b.width(), a.width());
		});

		final var lineWidth = Math.max(minLineWidth, layouts.stream().mapToDouble(ComponentLayout::width).max().orElse(0));
		var x = 0.0; // left of the next component
		var y = 0.0; // top of the current row
		var bottom = 0.0; // bottom of the current row
		for (var layout : layouts) {
			if (x > 0 && x + layout.width() > lineWidth) { // start a new row
				x = 0;
				y = bottom + vGap;
			}
			for (var entry : layout.points().entrySet()) {
				result.accept(tar2src.get(entry.getKey()), new Point(x + entry.getValue().getX() - layout.minX(), y + entry.getValue().getY() - layout.minY()));
			}
			bottom = Math.max(bottom, y + layout.height());
			x += layout.width() + hGap;
		}
	}
}
