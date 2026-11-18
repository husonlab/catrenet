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
import jloda.fx.window.NotificationManager;

import java.io.IOException;

/**
 * verifies the current input
 * Daniel Huson, 7.2019
 */
public class VerifyInput {
    /**
     * verifies the correctness of the current input food set and reactions, and brings the input reaction system up
     * to date with the text of the two input areas. If the text can't be parsed, the error is reported and the input
     * reaction system is left as it is
     *
     * @return true, if successful
     */
    public static boolean verify(MainWindow window) {
        final var error = update(window);
        if (error != null) {
            NotificationManager.showError(error);
            return false;
        }

        noteInhibitions(window);
        return true;
    }

    /**
     * if the input reaction system contains inhibitions, reports once per document that some computations ignore them
     */
    public static void noteInhibitions(MainWindow window) {
        final ReactionSystem reactionSystem = window.getDocument().getInputReactionSystem();
        reactionSystem.updateIsInhibitorsPresent();
        if (!window.getDocument().isWarnedAboutInhibitions() && reactionSystem.isInhibitorsPresent()) {
            final String message = "Input catalytic reaction system contains inhibitions. These are ignored in the computation of maxCAF, maxRAF and maxPseudoRAF";
            window.getLogStream().println(message);
            NotificationManager.showInformation(message);
            window.getDocument().setWarnedAboutInhibitions(true);
        }
    }

    /**
     * brings the input reaction system up to date with the text of the two input areas, without reporting anything.
     * Nothing is done if the text has not changed since it was last parsed. If the text can't be parsed, as is the
     * case while a reaction is being typed, then nothing is changed
     *
     * @return true, if the text could be parsed
     */
    public static boolean sync(MainWindow window) {
        return !window.getDocument().isInputTextChanged() || update(window) == null;
    }

    /**
     * parses the text of the two input areas and, if that succeeds, replaces the content of the input reaction
     * system by the result, unless they are the same already
     *
     * @return null, if successful, otherwise the error message
     */
    public static String update(MainWindow window) {
        final var controller = window.getController();
        final ReactionSystem parsed;
        try {
            parsed = ModelIO.parse(controller.getInputFoodTextArea().getText(), controller.getInputTextArea().getText(), window.getDocument().getReactionNotation());
        } catch (IOException ex) {
            return ex.getMessage();
        }
        final var reactionSystem = window.getDocument().getInputReactionSystem();
        if (!reactionSystem.getFoods().equals(parsed.getFoods()))
            reactionSystem.getFoods().setAll(parsed.getFoods());
        if (!reactionSystem.getReactions().equals(parsed.getReactions()))
            reactionSystem.getReactions().setAll(parsed.getReactions());
        window.getDocument().setInputTextChanged(false);
        return null;
    }
}
