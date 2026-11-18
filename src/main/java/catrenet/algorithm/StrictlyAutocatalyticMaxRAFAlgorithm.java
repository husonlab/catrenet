/*
 *  StrictlyAutocatalyticMaxRAFAlgorithm.java Copyright (C) 2024 Daniel H. Huson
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
import catrenet.model.ReactionSystem;
import jloda.util.CanceledException;
import jloda.util.StringUtils;
import jloda.util.progress.ProgressListener;

import java.util.*;

/**
 * computes the partially autocatalytic Max RAF.
 * Daniel Huson, 7.2023
 * Based on notes by Mike Steel
 */
public class StrictlyAutocatalyticMaxRAFAlgorithm extends AlgorithmBase {
    public static final String Name = "Strictly Autocatalytic Max RAF";

    @Override
    public String getName() {
        return Name;
    }

    @Override
    public String getDescription() {
        return "computes a Max RAF that has the additional property that any contained reaction requires at least one molecule type for catalyzation that is not in the food set [HXRS23]";
    }

    /**
     * computes the strictly autocatalytic Max RAF: the largest RAF in which every reaction is catalyzed by a catalyst
     * that does not consist of food molecules only.
     * Inhibitions are ignored.
     * Any catalyst (that is, any alternative of the catalyst expression) that consists of food molecules only is
     * removed, reactions that are left without a catalyst are removed, and then the Max RAF is computed
     *
     * @returns result, empty, it none exists
     */
    public ReactionSystem apply(ReactionSystem input, ProgressListener progress) throws CanceledException {
        final var inputFood = new HashSet<>(input.getFoods());
        final var original = new HashMap<String, Reaction>();

        final var work = new ReactionSystem(input.getName());
        work.getFoods().setAll(input.getFoods());
        for (var reaction : input.getReactions()) {
            final var nonFoodCatalysts = new ArrayList<String>();
            for (var conjunction : reaction.getCatalystConjunctions()) {
                if (!conjunction.getName().isEmpty() && !inputFood.containsAll(MoleculeType.valuesOf(conjunction.getName().split("&"))))
                    nonFoodCatalysts.add(conjunction.getName());
            }
            if (!nonFoodCatalysts.isEmpty()) {
                final var restricted = new Reaction(reaction);
                restricted.setCatalysts(StringUtils.toString(nonFoodCatalysts, ","));
                work.getReactions().add(restricted);
                original.put(reaction.getName(), reaction);
            }
        }

        final var maxRAF = new MaxRAFAlgorithm().apply(work, progress);

        // report the reactions as they were given, not with the restricted catalysts
        final var result = new ReactionSystem();
        result.setName(Name);
        for (var reaction : maxRAF.getReactions())
            result.getReactions().add(original.get(reaction.getName()));
        if (result.size() > 0)
            result.getFoods().setAll(result.computeMentionedFoods(input.getFoods()));
        return result;
    }
}
