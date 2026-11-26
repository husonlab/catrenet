/*
 *  Save.java Copyright (C) 2024 Daniel H. Huson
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

import catrenet.model.ReactionSystem;
import catrenet.window.MainWindow;
import catrenet.window.Messages;
import javafx.stage.FileChooser;
import jloda.fx.util.FileChooserManager;
import jloda.fx.util.ProgramProperties;
import jloda.fx.util.RecentFilesManager;
import jloda.fx.util.TextFileFilter;
import jloda.fx.window.NotificationManager;
import jloda.util.FileUtils;

import java.io.File;
import java.io.IOException;

/**
 * save reactions and food set
 * Daniel Huson, 6.2019
 */
public class Save {
    /**
     * save a reaction system to a file, in the notation that is used for output
     *
	 */
    public static void apply(File file, MainWindow window, ReactionSystem reactionSystem) throws IOException {
        try (var w = FileUtils.getOutputWriterPossiblyZIPorGZIP(file.getPath())) { // compressed, if the name ends on .gz
            ModelIO.write(reactionSystem, w, true, window.getDocument().getReactionNotation(), window.getDocument().getArrowNotation());
        }
    }

    /**
     * save the input to a file. The text of the food and reactions input areas is written as typed, so that comments,
     * coefficients and the formatting are kept. The text is also written if it currently contains an error.
     * A file that was opened with Windows line ends is written with them again
     */
    public static void saveInput(File file, MainWindow window) throws IOException {
        final var controller = window.getController();
        final var content = ModelIO.compose(controller.getInputFoodTextArea().getText(), controller.getInputTextArea().getText(), window.getDocument().isFoodLast());
        try (var w = FileUtils.getOutputWriterPossiblyZIPorGZIP(file.getPath())) { // compressed, if the name ends on .gz
            w.write(window.getDocument().isWindowsLineEnds() ? content.replace("\n", "\r\n") : content);
        }
    }

    /**
     * show save dialog
     *
     * @return true, if saved
     */
    public static boolean showSaveDialog(MainWindow window) {
        final FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save File - " + ProgramProperties.getProgramVersion());

        File currentFile = new File(window.getDocument().getFileName());

        fileChooser.getExtensionFilters().addAll(CRSFileFilter.getInstance(), TextFileFilter.getInstance());

        if (!currentFile.isDirectory()) {
            fileChooser.setInitialDirectory(currentFile.getParentFile());
			fileChooser.setInitialFileName(FileUtils.replaceFileSuffix(currentFile.getName(), ""));
        } else {
            FileChooserManager.applyInitialDirectory(fileChooser, "SaveFileDir");
        }

        final File selectedFile = fileChooser.showSaveDialog(window.getStage());

        if (selectedFile != null) {
            try {
                saveInput(selectedFile, window);
                window.getDocument().setFileName(selectedFile.getPath());
                FileChooserManager.rememberDirectory(selectedFile, "SaveFileDir");
                NotificationManager.showInformation("Saved to file: " + selectedFile);
                RecentFilesManager.getInstance().insertRecentFile(selectedFile.getPath());
				window.getDocument().setDirty(false);
                return true;
            } catch (IOException ex) {
                Messages.error(window, "Save failed: " + ex.getMessage());
            }
        }
        return false;

    }
}
