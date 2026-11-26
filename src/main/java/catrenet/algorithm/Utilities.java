/*
 *  Utilities.java Copyright (C) 2024 Daniel H. Huson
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

package catrenet.algorithm;

import catrenet.model.MoleculeType;
import catrenet.model.Reaction;

import java.util.*;
import java.util.stream.Collectors;

/**
 * some utilities
 * Daniel Huson, 4.2020
 */
public class Utilities {
    /**
     * add molecules mentioned as products to the given list of existing molecules
     *
     * @param molecules existing molecules
     * @return extended food set
     */
    public static Set<MoleculeType> addAllMentionedProducts(Collection<MoleculeType> molecules, Collection<Reaction> reactions) {
        final Set<MoleculeType> result = new TreeSet<>(molecules);
        result.addAll(reactions.stream().filter(r -> r.getDirection() == Reaction.Direction.forward || r.getDirection() == Reaction.Direction.both).map(Reaction::getProducts).flatMap(Collection::stream).collect(Collectors.toList()));
        result.addAll(reactions.stream().filter(r -> r.getDirection() == Reaction.Direction.reverse || r.getDirection() == Reaction.Direction.both).map(Reaction::getReactants).flatMap(Collection::stream).collect(Collectors.toList()));

        return result;
    }

    /**
     * gets the closure of the set of molecules with respect to the set of reactions, ignoring catalysts and inhibitors
     *
     * @param molecules existing molecules
     * @return extended food set
     */
    public static Set<MoleculeType> computeClosure(Collection<MoleculeType> molecules, Collection<Reaction> reactions) {
        // Each reaction gives one rule per direction: once all molecules that it needs are present, the molecules that it
        // gives are present. Each rule counts the molecules that it is still waiting for, and each molecule knows the
        // rules that wait for it. So every reaction is looked at once, not once for each round of a repeated scan
        final var needs = new ArrayList<Set<MoleculeType>>();
        final var gives = new ArrayList<Set<MoleculeType>>();
        for (var reaction : reactions) {
            if (reaction.getDirection() == Reaction.Direction.forward || reaction.getDirection() == Reaction.Direction.both) {
                needs.add(reaction.getReactants());
                gives.add(reaction.getProducts());
            }
            if (reaction.getDirection() == Reaction.Direction.reverse || reaction.getDirection() == Reaction.Direction.both) {
                needs.add(reaction.getProducts());
                gives.add(reaction.getReactants());
            }
        }

        final var present = new HashSet<>(molecules);
        final var arrived = new ArrayDeque<MoleculeType>(); // molecules that have become present and whose rules have not yet been told
        final var waiting = new int[needs.size()]; // number of molecules that a rule is still waiting for
        final var rulesWaitingFor = new HashMap<MoleculeType, List<Integer>>();
        final var ready = new ArrayDeque<Integer>(); // rules that wait for nothing

        for (var rule = 0; rule < needs.size(); rule++) {
            for (var molecule : needs.get(rule)) {
                if (!present.contains(molecule)) {
                    waiting[rule]++;
                    rulesWaitingFor.computeIfAbsent(molecule, k -> new ArrayList<>()).add(rule);
                }
            }
            if (waiting[rule] == 0)
                ready.add(rule);
        }

        while (!ready.isEmpty() || !arrived.isEmpty()) {
            while (!ready.isEmpty()) {
                for (var molecule : gives.get(ready.poll())) {
                    if (present.add(molecule))
                        arrived.add(molecule);
                }
            }
            if (!arrived.isEmpty()) {
                final var rules = rulesWaitingFor.get(arrived.poll());
                if (rules != null) {
                    for (var rule : rules) {
                        if (--waiting[rule] == 0)
                            ready.add(rule);
                    }
                }
            }
        }
        return new TreeSet<>(present);
    }

    /**
     * filter reactions to only keep those that can be run given the current food. Inhibitions are ignored
     *
     * @return filtered reactions
     */
    public static Set<Reaction> filterReactions(Collection<MoleculeType> food, Collection<Reaction> reactions) {
        // in the order in which the reactions are given, so that results come out in the same order in every run
        return reactions.stream().filter(r -> r.isCatalyzedAndHasAllReactants(food, r.getDirection())).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * the molecules that a reaction provides when it runs: its products (forward), its reactants (reverse), or both (two-way)
     */
    public static Set<MoleculeType> outputs(Reaction reaction) {
        return addAllMentionedProducts(Collections.emptySet(), Collections.singleton(reaction));
    }
}
