/*
 * SetupPrecedenceReactionNetwork.java Copyright (C) 2026 Daniel H. Huson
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
 *
 */

package catrenet.view;

import catrenet.model.MoleculeType;
import catrenet.model.Reaction;
import catrenet.model.ReactionSystem;
import jloda.graph.Edge;
import jloda.graph.Graph;
import jloda.graph.Node;
import jloda.util.IteratorUtils;
import jloda.util.SetUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

import static catrenet.algorithm.Utilities.computeClosure;

public class SetupPrecedenceReactionNetwork {
	/**
	 * apply
	 */
	public static void apply(Graph reactionGraph, ReactionSystem reactionSystem) {
		System.err.println("Computing Precedence Reaction Network");

		reactionGraph.clear();


		var allReactions = reactionSystem.getReactions();

		final var reactionNodeMap = new HashMap<Reaction, Node>();

		allReactions.forEach(r -> reactionNodeMap.put(r, reactionGraph.newNode(r)));

		var food = reactionSystem.getFoods();

		for (var r1 : allReactions) {
			Set<MoleculeType> closure = null; // what can be made without r1, computed once per reaction, when first needed
			for (var r2 : allReactions) {
				if (r2 == r1)
					continue; // a reaction does not precede itself, and the graph has no self edges
				var intersection = IteratorUtils.asList(SetUtils.intersection(r1.getProducts(), r2.getReactants()));
				if (!intersection.isEmpty()) {
					if (closure == null) {
						var reactions = new HashSet<>(allReactions);
						reactions.remove(r1);
						closure = computeClosure(food, reactions);
					}
					for (var x : intersection) {
						if (!closure.contains(x)) {
							var v = reactionNodeMap.get(r1);
							var w = reactionNodeMap.get(r2);
							reactionGraph.newEdge(v, w, EdgeType.Association);
							break;
						}
					}
				}
			}
		}

		System.err.printf("Nodes: %d, Edges: %d%n", reactionGraph.getNumberOfNodes(), reactionGraph.getNumberOfEdges());

		if (false) {
			System.err.print("Transitive reduction: " + reactionGraph.getNumberOfEdges() + " -> ");
			System.err.flush();
			applyTransitiveReduction(reactionGraph);
			System.err.println(+reactionGraph.getNumberOfEdges());
		}
	}

	public static void applyTransitiveReduction(Graph graph) {
		final var toDelete = new HashSet<Edge>();
		for (var e : graph.edges()) {
			for (var f : e.getSource().outEdges()) {
				if (f != e) {
					for (var g : f.getTarget().outEdges()) {
						if (g.getTarget() == e.getTarget()) {
							toDelete.add(e);
							break;
						}
					}
				}
			}
		}
		for (var e : toDelete) {
			graph.deleteEdge(e);
		}
	}

}
