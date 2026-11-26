/*
 *  VerifyInput.java Copyright (C) 2024 Daniel H. Huson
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

package catrenet.action;

import catrenet.io.ModelIO;
import catrenet.model.ReactionSystem;
import catrenet.window.MainWindow;
import catrenet.window.Messages;
import javafx.application.Platform;
import jloda.fx.util.BasicFX;
import jloda.fx.window.NotificationManager;

import java.io.IOException;

/**
 * verifies the current input
 * Daniel Huson, 7.2019
 */
public class VerifyInput {
    /**
     * a problem in the input text
     *
     * @param message the problem
     * @param inFood  the problem is in the food input area, otherwise in the reactions input area
     * @param line    the line in that input area, starting at 1, or 0, if unknown
     */
    private record Problem(String message, boolean inFood, int line) {
    }

    /**
     * verifies the correctness of the current input food set and reactions, and brings the input reaction system up
     * to date with the text of the two input areas. If the text can't be parsed, the error is reported, the line is
     * selected, and the input reaction system is left as it is
     *
     * @return true, if successful
     */
    public static boolean verify(MainWindow window) {
        return verify(window, "");
    }

    /**
     * verifies the current input, see verify(MainWindow)
     *
     * @param context text to put in front of an error message, such as the file that the input comes from
     * @return true, if successful
     */
    public static boolean verify(MainWindow window, String context) {
        final var problem = parseAndUpdate(window);
        if (problem != null) {
            window.getDocument().setInputTextChanged(false); // has been reported, so report again only once the text has changed
            Messages.error(window, context + problem.message());
            if (problem.line() > 0) {
                final var controller = window.getController();
                BasicFX.gotoAndSelectLine(problem.inFood() ? controller.getInputFoodTextArea() : controller.getInputTextArea(), problem.line(), -1);
            }
            return false;
        }
        noteWhatIsIgnored(window);
        return true;
    }

    /**
     * verifies the current input, if it has changed since it was last parsed, see verify(MainWindow)
     *
     * @return true, if the input reaction system is up to date with the input text
     */
    public static boolean verifyIfChanged(MainWindow window) {
        return !window.getDocument().isInputTextChanged() || verify(window);
    }

    /**
     * brings the input reaction system up to date with the text of the two input areas, without reporting anything.
     * Nothing is done if the text has not changed since it was last parsed. If the text can't be parsed, as is the
     * case while a reaction is being typed, then nothing is changed
     *
     * @return true, if the input reaction system is up to date with the input text
     */
    public static boolean sync(MainWindow window) {
        return !window.getDocument().isInputTextChanged() || parseAndUpdate(window) == null;
    }

    /**
     * parses the text of the two input areas and brings the input reaction system up to date, see parseAndUpdate
     *
     * @return null, if successful, otherwise the error message
     */
    public static String update(MainWindow window) {
        final var problem = parseAndUpdate(window);
        return problem == null ? null : problem.message();
    }

    /**
     * parses the text of the two input areas and, if that succeeds, replaces the content of the input reaction
     * system by the result, unless they are the same already. When the input reaction system changes, everything
     * that was computed from it is discarded
     *
     * @return null, if successful, otherwise the problem
     */
    private static Problem parseAndUpdate(MainWindow window) {
        final var controller = window.getController();
        final ReactionSystem parsed;
        try {
            parsed = ModelIO.parse(controller.getInputFoodTextArea().getText(), controller.getInputTextArea().getText(), window.getDocument().getReactionNotation());
        } catch (ModelIO.InputException ex) {
            return new Problem(ex.getMessage(), ex.isInFood(), ex.getLine());
        } catch (IOException ex) {
            return new Problem(ex.getMessage(), false, 0);
        }
        final var reactionSystem = window.getDocument().getInputReactionSystem();
        final var changed = !reactionSystem.getFoods().equals(parsed.getFoods()) || !reactionSystem.getReactions().equals(parsed.getReactions());
        if (changed) {
            final var hadContent = reactionSystem.size() > 0 || reactionSystem.getFoodSize() > 0;
            if (!reactionSystem.getFoods().equals(parsed.getFoods()))
                reactionSystem.getFoods().setAll(parsed.getFoods());
            if (!reactionSystem.getReactions().equals(parsed.getReactions()))
                reactionSystem.getReactions().setAll(parsed.getReactions());
            if (hadContent)
                discardResults(window);
        }
        window.getDocument().setInputTextChanged(false);
        return null;
    }

    /**
     * discards everything that was computed from the previous input reaction system: the results of computations
     * and their tabs, the dependency networks, the parsed reactions and the drawing of the network. If the Network
     * tab is showing, the network is drawn again
     */
    private static void discardResults(MainWindow window) {
        final var document = window.getDocument();
        final var controller = window.getController();
        final var input = document.getInputReactionSystem();

        for (var reactionSystem : document.getReactionSystems().values()) {
            if (reactionSystem != input)
                reactionSystem.clear();
        }
        document.setReactionDependencyNetwork(null);
        document.setMoleculeDependencyNetwork(null);
        window.getTabManager().clearAll();
        controller.getParsedReactionsTextArea().clear();

        ComputeGraph.clear(window);
        if (controller.getNetworkTab().isSelected()) {
            // later, because this may have been called while the network is being drawn, and then it is not empty by then
            Platform.runLater(() -> {
                if (controller.getNetworkTab().isSelected() && window.getReactionGraphView().getReactionGraph().getNumberOfNodes() == 0
                    && !controller.getComputeNetworkMenuItem().isDisable() && controller.getComputeNetworkMenuItem().getOnAction() != null)
                    controller.getComputeNetworkMenuItem().getOnAction().handle(null);
            });
        }
    }

    /**
     * notes in the log, once per input, that inhibitions are ignored by some computations and that coefficients are
     * ignored by all of them
     */
    public static void noteWhatIsIgnored(MainWindow window) {
        final ReactionSystem reactionSystem = window.getDocument().getInputReactionSystem();
        reactionSystem.updateIsInhibitorsPresent();
        if (!window.getDocument().isWarnedAboutInhibitions() && reactionSystem.isInhibitorsPresent()) {
            window.getDocument().setWarnedAboutInhibitions(true);
            final var message = "Input catalytic reaction system contains inhibitions. These are ignored in the computation of maxCAF, maxRAF and maxPseudoRAF";
            window.getLogStream().println(message);
            NotificationManager.showInformation(message);
        }
        if (!window.getDocument().isWarnedAboutCoefficients() && reactionSystem.getReactions().stream().anyMatch(r -> r.hasCoefficients())) {
            window.getDocument().setWarnedAboutCoefficients(true);
            window.getLogStream().println("Input catalytic reaction system contains coefficients. These are kept when the input is saved, but are ignored in all computations");
        }
    }
}
