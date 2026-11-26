/*
 *  ComputeGraph.java Copyright (C) 2024 Daniel H. Huson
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

import catrenet.window.MainWindow;
import catrenet.window.MainWindowController;

/**
 * compute the graph
 * Daniel Huson, 2.2020
 */
public class ComputeGraph {
    public static void apply(MainWindow window, MainWindowController controller) {
        stopAnimation(window);
        window.getReactionGraphView().update();
    }

    /**
     * removes the drawing of the network. It is computed again when the network is next shown
     */
    public static void clear(MainWindow window) {
        stopAnimation(window);
        window.getReactionGraphView().clear();
    }

    private static void stopAnimation(MainWindow window) {
        final var controller = window.getController();
        window.getReactionGraphView().getMoleculeFlowAnimation().setPlaying(false);
        controller.getAnimateCAFCheckMenuItem().setSelected(false);
        controller.getAnimateRAFCheckMenuItem().setSelected(false);
        controller.getAnimateMaxRAFCheckMenuItem().setSelected(false);
    }
}
