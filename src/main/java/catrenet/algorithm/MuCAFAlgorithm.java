/*
 *  MuCAFAlgorithm.java Copyright (C) 2024 Daniel H. Huson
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
import jloda.util.CollectionUtils;
import jloda.util.progress.ProgressListener;

import java.util.*;

/**
 * computes a maximally uninhibited CAF (MU CAF)
 * Daniel Huson, 7.2019
 * Based on notes by Mike Steel
 */
public class MuCAFAlgorithm extends AlgorithmBase {
    public static final String Name = "MU CAF";

    @Override
    public String getName() {
        return Name;
    }

	@Override
	public String getDescription() {
		return "computes one maximal uninhibited CAF";
	}

	/**
     * computes a MU CAF
     *
     * @param input - unexpanded catalytic reaction system
     * @return MU CAF or empty set
     */
    public ReactionSystem apply(ReactionSystem input, ProgressListener progress) throws CanceledException {
        final ReactionSystem result = new ReactionSystem();
        result.setName(Name);

		final ArrayList<Reaction> inputReactions = CollectionUtils.randomize(input.getReactions(), new Random());
		final Set<MoleculeType> inputFood = new TreeSet<>(input.getFoods());

        final ArrayList<Set<MoleculeType>> molecules = new ArrayList<>();
        final ArrayList<Set<Reaction>> reactions = new ArrayList<>();
        final ArrayList<Set<MoleculeType>> inhibitions = new ArrayList<>();

        molecules.add(0, inputFood);
        reactions.add(0, new HashSet<>());
        inhibitions.add(0, new HashSet<>());

        progress.setMaximum(100);
        int i = 0;
        while (true) {
            i++;

            // a reaction can be added, if it can run on the molecules present, is not inhibited by any molecule that
            // is present or that it provides itself, and does not provide an inhibitor of a reaction already chosen
            Reaction anUninhibitedReaction = null;
			for (Reaction reaction : CollectionUtils.difference(inputReactions, reactions.get(i - 1))) {
				if (reaction.isCatalyzedAndHasAllReactants(molecules.get(i - 1), reaction.getDirection())) {
					final Set<MoleculeType> outputs = Utilities.outputs(reaction);
					final Set<MoleculeType> present = molecules.get(i - 1);
					final Set<MoleculeType> inhibitorsOfChosen = inhibitions.get(i - 1);
					if (reaction.getInhibitions().stream().noneMatch(m -> present.contains(m) || outputs.contains(m))
						&& outputs.stream().noneMatch(inhibitorsOfChosen::contains)) {
						anUninhibitedReaction = reaction;
						break;
					}
				}
			}

            if (anUninhibitedReaction != null) {
				reactions.add(i, CollectionUtils.union(reactions.get(i - 1), Collections.singleton(anUninhibitedReaction)));
				molecules.add(i, Utilities.addAllMentionedProducts(molecules.get(i - 1), reactions.get(i)));
				inhibitions.add(i, CollectionUtils.union(inhibitions.get(i - 1), anUninhibitedReaction.getInhibitions()));
            } else
                break;
            progress.setProgress(reactions.size());
        }

        if (reactions.get(i - 1).size() > 0) {
            result.getReactions().setAll(reactions.get(i - 1));
            result.getFoods().setAll(result.computeMentionedFoods(input.getFoods()));
        }

        return result;
    }
}
