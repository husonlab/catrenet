/*
 *  MinRAFGeneratingElement.java Copyright (C) 2024 Daniel H. Huson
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
import javafx.beans.property.IntegerProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import jloda.fx.window.NotificationManager;
import catrenet.window.Messages;
import jloda.util.CanceledException;
import jloda.util.SetUtils;
import jloda.util.StringUtils;
import jloda.util.progress.ProgressListener;

import java.util.ArrayList;
import java.util.Collection;

import static catrenet.io.ModelIO.FORMAL_FOOD;

/**
 * Identifies a subset of the maxRAF that is (i) a RAF and (ii) generates a given element x (not in the food set) and (iii) which is minimal amongst all such sets satisfying (i) and (ii).
 * Daniel Huson, 7.2023
 * Based on notes by Mike Steel
 */
public class MinRAFGeneratingElement extends AlgorithmBase {
    public static final String Name = "Min RAF Generating Element";

    private final MinIRAFHeuristic minIRAFHeuristic;


    private final ObservableList<MoleculeType> targets = FXCollections.observableArrayList();

    public MinRAFGeneratingElement() {
        this.minIRAFHeuristic = new MinIRAFHeuristic();
    }

    @Override
    public String getName() {
        return Name;
    }

    @Override
    public String getDescription() {
        return "Identifies a subset of the maxRAF that is (i) a RAF and (ii) generates a given element x (not in the food set) and (iii) which is minimal amongst all such sets satisfying (i) and (ii)";
    }

    public ObservableList<MoleculeType> getTargets() {
        return targets;
    }

    /**
     * Identifies a subset of the maxRAF that is (i) a RAF and (ii) generates a given element x (not in the food set) and (iii) which is minimal amongst all such sets satisfying (i) and (ii).
     *
     * @param input - unexpanded catalytic reaction system
     * @return Min RAF generating a specific element
     */
    public ReactionSystem apply(ReactionSystem input, ProgressListener progress) throws CanceledException {
        var resultSystemName = "";
        if (getTargets().size() == 1)
            resultSystemName = (Name + " '" + getTargets().get(0).getName() + "'");
        else
            resultSystemName = (Name + " '" + getTargets().size() + " targets'");

        var empty = new ReactionSystem();
        empty.setName(resultSystemName);

        if (getTargets().isEmpty()) {
            Messages.warning(null, "Min RAF Generating Element: no targets selected");
            return empty;
        } else if (SetUtils.intersect(input.getFoods(), getTargets())) {
            Messages.warning(null, "Min RAF Generating Element: a target element is contained in the food set");
            return empty;
        }

        var maxRAF = (new MaxRAFAlgorithm()).apply(input, progress);
        if (maxRAF.size() == 0) {
            Messages.note(null, "Min RAF Generating Element: the Max RAF is empty");
            return empty;
        }

        var augmented = new ReactionSystem();
        augmented.getFoods().addAll(maxRAF.getFoods());
        for (var r : maxRAF.getReactions()) {
            var r1 = new Reaction(r);
            for (var target : getTargets()) {
                r1.setCatalysts(andItemToAll(r1.getCatalystConjunctions(), target));
            }
            augmented.getReactions().add(r1);
        }

        var iRAF = minIRAFHeuristic.apply(augmented, progress);
        iRAF.setName(resultSystemName);
        if (iRAF.size() == 0) {
            Messages.note(null, "Min RAF Generating Element: the irreducible RAF is empty");
            return empty;
        }
        var coreRAF = new CoreRAFAlgorithm().apply(augmented, progress);

        if (coreRAF.size() > 0) {
            NotificationManager.showInformation("Irreducible is unique");
        }

        // report the reactions as they were given, not the copies whose catalysts were extended by the targets
        var original = new java.util.HashMap<String, Reaction>();
        for (var r : maxRAF.getReactions())
            original.put(r.getName(), r);
        var result = new ReactionSystem();
        result.setName(resultSystemName);
        for (var r : iRAF.getReactions())
            result.getReactions().add(original.get(r.getName()));
        result.getFoods().setAll(result.computeMentionedFoods(input.getFoods()));
        return result;
    }

    public static String andItemToAll(Collection<MoleculeType> conjunctions, MoleculeType x) {
        if (conjunctions.isEmpty() || conjunctions.stream().allMatch(m -> m.equals(FORMAL_FOOD) || m.getName().isEmpty())) { // no catalyst needed, whether given as the formal food or as empty brackets
            conjunctions.clear();
            return x.getName();
        } else {
            var result = new ArrayList<MoleculeType>();
            for (var one : conjunctions) {
                if (one.equals(x))
                    result.add(x);
                else result.add(MoleculeType.valueOf(one.getName() + "&" + x));
            }
            return StringUtils.toString(result, ",");
        }
    }

    public IntegerProperty numberOfRandomInsertionOrdersProperty() {
        return minIRAFHeuristic.numberOfRandomInsertionOrdersProperty();
    }
}
