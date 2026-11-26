/*
 *  Messages.java Copyright (C) 2026 Daniel H. Huson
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

package catrenet.window;

import javafx.application.Platform;
import jloda.fx.window.MainWindowManager;
import jloda.fx.window.NotificationManager;

import java.io.PrintStream;

/**
 * reports errors and warnings to the user. Notifications are switched off by default, and a notification shows only the
 * start of a long message. So each message is also written in full to the Log tab of the window, and the Log tab is
 * shown, so that a command that could not be carried out does not seem to do nothing
 */
public class Messages {
	/**
	 * report an error
	 *
	 * @param window the window, or null, for the window that last had the focus
	 */
	public static void error(MainWindow window, String message) {
		report(window, "Error: " + message, true);
		NotificationManager.showError(message);
	}

	/**
	 * report why something was not done
	 *
	 * @param window the window, or null, for the window that last had the focus
	 */
	public static void warning(MainWindow window, String message) {
		report(window, "Warning: " + message, true);
		NotificationManager.showWarning(message);
	}

	/**
	 * note something in the log, without showing the Log tab
	 *
	 * @param window the window, or null, for the window that last had the focus
	 */
	public static void note(MainWindow window, String message) {
		report(window, message, false);
		NotificationManager.showWarning(message);
	}

	/**
	 * report an error, for code that knows the log of its window, but not the window
	 */
	public static void error(MainWindowController controller, PrintStream logStream, String message) {
		runInFXThread(() -> {
			logStream.println("\nError: " + message);
			showLogTab(controller);
		});
		NotificationManager.showError(message);
	}

	private static void report(MainWindow window0, String text, boolean showLogTab) {
		if (window0 == null && MainWindowManager.getInstance().size() == 0)
			return; // no window, as in the command-line tools: the notification manager writes the message to standard error
		runInFXThread(() -> {
			final var window = (window0 != null ? window0 : (MainWindowManager.getInstance().getLastFocusedMainWindow() instanceof MainWindow lastFocused ? lastFocused : null));
			if (window != null) {
				window.getLogStream().println("\n" + text);
				if (showLogTab)
					showLogTab(window.getController());
			}
		});
	}

	/**
	 * shows the Log tab. This is done a moment later, so that the Log tab stays in front if the command that is
	 * being carried out selects another tab
	 */
	private static void showLogTab(MainWindowController controller) {
		Platform.runLater(() -> {
			final var tab = controller.getLogTab();
			if (tab != null && tab.getTabPane() != null)
				tab.getTabPane().getSelectionModel().select(tab);
		});
	}

	private static void runInFXThread(Runnable runnable) {
		if (Platform.isFxApplicationThread())
			runnable.run();
		else
			Platform.runLater(runnable);
	}
}
