/*
 *  FileOpener.java Copyright (C) 2024 Daniel H. Huson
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

package catrenet.io;

import catrenet.action.ImportWimsFormat;
import catrenet.action.NewWindow;
import catrenet.view.ReactionGraphView;
import catrenet.action.VerifyInput;
import catrenet.settings.ReactionNotation;
import catrenet.window.MainWindow;
import catrenet.window.Messages;
import jloda.fx.util.RecentFilesManager;
import jloda.fx.window.MainWindowManager;
import jloda.fx.window.NotificationManager;
import jloda.util.FileUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.function.Consumer;

/**
 * opens a file
 * Daniel Huson, 6.2019
 */
public class FileOpener implements Consumer<String> {

	@Override
	public void accept(String fileName) {
		accept(fileName, fileName, null);
	}

	public void accept(String fileName, String title, MainWindow window) {
		if (window == null) {
			window = (MainWindow) MainWindowManager.getInstance().getLastFocusedMainWindow();
		}
		if (window == null || !window.isEmpty()) {
			window = NewWindow.apply();
		}
		var reactionSystem = window.getInputReactionSystem();

        try {
            final ArrayList<String> inputLines;
            final boolean imported;

            if (ImportWimsFormat.isInWimsFormat(fileName)) {
                inputLines = ImportWimsFormat.importToString(fileName);
				imported = true;
            } else {
				inputLines = FileUtils.getLinesFromFile(fileName);
				var lines = FileUtils.getFirstLinesFromFile(new File(fileName), 10);
                if (lines == null)
					throw new IOException("Can't read file");
				imported = false;
            }

            // all lines are considered, the file may start with many comment lines
            if (ReactionNotation.detectNotation(inputLines) == null) {
                throw new IOException("Couldn't detect 'full', 'sparse' or 'tabbed' file format");
            }

			// only now, so that a file that can't be opened leaves the window as it was
			window.getDocument().setFileName(imported && !fileName.startsWith(FileUtils.PREFIX_TO_INDICATE_TO_PARSE_FILENAME_STRING) ? FileUtils.getFileWithNewUniqueName(FileUtils.replaceFileSuffix(fileName, ".crs")).getPath() : title);

			// the text is shown as it is written in the file, so that saving it keeps comments, coefficients and formatting
			var text = ModelIO.split(inputLines);
			window.getController().getInputFoodTextArea().setText(text.food());
			window.getController().getInputTextArea().setText(text.reactions());
			window.getDocument().setFoodLast(text.foodLast());
			window.getDocument().setWindowsLineEnds(!imported && FileUtils.determineEndOfLinesBytes(fileName) == 2);
			window.getDocument().setDirty(imported); // an imported file has not yet been saved in CRS format

			if (fileName.equals(title))
				RecentFilesManager.getInstance().insertRecentFile(fileName);

			// if the file contains a mistake, its text is shown all the same, so that the mistake can be corrected
			if (VerifyInput.verify(window, "File '" + FileUtils.getFileNameWithoutPath(title) + "' contains a mistake. ")) {
				var infoString = "\nRead " + reactionSystem.size() + " reactions" + (reactionSystem.getNumberOfTwoWayReactions() > 0 ? " (" + reactionSystem.getNumberOfTwoWayReactions() + " two-way)" : "")
								 + " and " + reactionSystem.getNumberOfFoodItems() + " food items from file: " + FileUtils.getFileNameWithoutPath(title);

				NotificationManager.showInformation(infoString);
				window.getLogStream().println(infoString);
			}

			window.getReactionGraphView().setLayoutType(ReactionGraphView.LayoutType.ForceDirected); // a newly opened file is first drawn with the force-directed layout
        } catch (Exception e) {
            Messages.error(window, "Can't open file '" + FileUtils.getFileNameWithoutPath(title) + "': " + e.getMessage());
        }
    }
}
