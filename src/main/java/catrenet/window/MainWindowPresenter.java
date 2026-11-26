/*
 *  MainWindowPresenter.java Copyright (C) 2024 Daniel H. Huson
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

import catrenet.action.*;
import catrenet.algorithm.*;
import catrenet.dialog.ExportReactionsForSelectedNodesDialog;
import catrenet.dialog.PolymerModelDialog;
import catrenet.dialog.exportlist.ExportList;
import catrenet.dialog.targets.TargetsDialog;
import catrenet.examples.ExamplesSupport;
import catrenet.io.*;
import catrenet.main.CatReNet;
import catrenet.main.Version;
import catrenet.model.MoleculeType;
import catrenet.model.ReactionSystem;
import catrenet.settings.SettingsView;
import catrenet.tab.TabManager;
import catrenet.tab.TextTab;
import catrenet.view.MoleculeFlowAnimation;
import catrenet.view.NodeView;
import catrenet.view.ReactionGraphView;
import catrenet.view.SelectionBindings;
import javafx.animation.Animation;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.*;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.Pane;
import javafx.stage.FileChooser;
import jloda.fx.control.ZoomableScrollPane;
import jloda.fx.print.Print;
import jloda.fx.service.UpdateService;
import jloda.fx.util.*;
import jloda.fx.window.MainWindowManager;
import jloda.fx.window.NotificationManager;
import jloda.fx.window.SplashScreen;
import jloda.fx.window.WindowGeometry;
import jloda.util.Basic;
import jloda.util.FileUtils;
import jloda.util.NumberUtils;
import jloda.util.StringUtils;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Consumer;

import static catrenet.io.ModelIO.FORMAL_FOOD;

/**
 * setup all control bindings
 * Daniel Huson, 7.2019
 */
public class MainWindowPresenter {
    private boolean computeImportance = false;

    public MainWindowPresenter(MainWindow mainWindow) {
        final ObjectProperty<javafx.scene.Node> printableNode = new SimpleObjectProperty<>();

        final var controller = mainWindow.getController();
        final var tabManager = mainWindow.getTabManager();
        final var graphView = mainWindow.getReactionGraphView();

        final var disableGraphItems = new SimpleBooleanProperty(true);
        final var disableFullGraphItems = new SimpleBooleanProperty(true);

        // these items only apply to the full network: nothing can flow in the other networks
        disableFullGraphItems.bind(disableGraphItems.or(graphView.graphTypeProperty().isNotEqualTo(ReactionGraphView.Type.fullNetwork))
                .or(mainWindow.getReactionGraphView().getMoleculeFlowAnimation().playingProperty()));

        disableGraphItems.bind(Bindings.createBooleanBinding(() -> mainWindow.getInputReactionSystem().size() == 0 || mainWindow.getInputReactionSystem().size() > mainWindow.getMaxGraphDisplaySize(), mainWindow.maxGraphDisplaySizeProperty(), mainWindow.getInputReactionSystem().sizeProperty()));

        final var algorithmsRunning = new SimpleIntegerProperty(0);
        final ChangeListener<Boolean> runningListener = (c, o, n) -> {
            if (n)
                algorithmsRunning.set(algorithmsRunning.get() + 1);
            else
                algorithmsRunning.set(algorithmsRunning.get() - 1);
        };

        // Save writes the text of the two input areas as typed, so any change of the text is a change of the document:
        final ChangeListener<String> textListener = (v, o, n) -> {
            mainWindow.getDocument().setDirty(true);
            mainWindow.getDocument().setInputTextChanged(true);
        };
        controller.getInputTextArea().textProperty().addListener(textListener);
        controller.getInputFoodTextArea().textProperty().addListener(textListener);

        // when the user leaves an input area, bring the input reaction system up to date with the text, if the text
        // can be parsed. This is not done while a computation is running on the input reaction system
        final ChangeListener<Boolean> focusListener = (v, o, n) -> {
            if (!n && algorithmsRunning.get() == 0)
                VerifyInput.sync(mainWindow);
        };
        controller.getInputTextArea().focusedProperty().addListener(focusListener);
        controller.getInputFoodTextArea().focusedProperty().addListener(focusListener);

        // whenever the network is computed, it is computed for the input as it is now. A mistake in the input is reported
        // once, and the network is then computed for the input as it was last read
        graphView.setBeforeUpdate(() -> {
            if (algorithmsRunning.get() == 0)
                VerifyInput.verifyIfChanged(mainWindow);
        });

        RecentFilesManager.getInstance().setFileOpener(FileOpenManager.getFileOpener());
        RecentFilesManager.getInstance().setupMenu(controller.getRecentFilesMenu());

        if (mainWindow.getStage() != null) {
            mainWindow.getStage().setOnCloseRequest(e -> {
                controller.getCloseMenuItem().getOnAction().handle(null);
                e.consume();
            });
        }

        controller.getParsedReactionsTextArea().focusedProperty().addListener(textAreaFocusChangeListener(controller, printableNode, controller.getParsedReactionsTextArea()));
        controller.getLogTextArea().focusedProperty().addListener(textAreaFocusChangeListener(controller, printableNode, controller.getLogTextArea()));

        controller.getOutputTabPane().getTabs().addListener((ListChangeListener<Tab>) z -> {
            while (z.next()) {
                for (Tab tab : z.getAddedSubList()) {
                    if (tab instanceof TextTab textTab) {
                        final TextArea textArea = textTab.getTextArea();
                        textArea.focusedProperty().addListener(textAreaFocusChangeListener(controller, printableNode, textArea));
                    }
                }
            }
        });

        controller.getNewMenuItem().setOnAction(e -> NewWindow.apply());

        controller.getNewPolymerModelMenuItem().setOnAction(e -> PolymerModelDialog.show(mainWindow));

        controller.getOpenMenuItem().setOnAction(FileOpenManager.createOpenFileEventHandler(mainWindow.getStage()));

        ExamplesSupport.install(controller.getOpenExampleMenu(), (s, t) -> (new FileOpener()).accept(FileUtils.PREFIX_TO_INDICATE_TO_PARSE_FILENAME_STRING + t, s, mainWindow));

        controller.getImportMenuItem().setOnAction(c -> ImportWimsFormat.apply(mainWindow.getStage()));

        controller.getExportSelectedNodesMenuItem().setOnAction(c -> ExportReactionsForSelectedNodesDialog.apply(mainWindow));
        controller.getExportSelectedNodesMenuItem().disableProperty().bind(graphView.getNodeSelection().emptyProperty());

        controller.getExportListOfReactionsMenuItem().setOnAction(c -> {
            if (VerifyInput.verify(mainWindow)) {
                final ExportList exportList = new ExportList(mainWindow);
                MainWindowManager.getInstance().addAuxiliaryWindow(mainWindow, exportList.getStage());
                exportList.getStage().show();
            }
        });
        controller.getExportListOfReactionsMenuItem().disableProperty().bind(mainWindow.getInputReactionSystem().sizeProperty().isEqualTo(0));

        controller.getExportNetworkGMLMenuItem().setOnAction(c -> {
            final var fileChooser = new FileChooser();
            fileChooser.setTitle("Export GML - " + ProgramProperties.getProgramVersion());
            var dir = new File(ProgramProperties.get("GMLDir", ""));
            if (dir.isDirectory())
                fileChooser.setInitialDirectory(dir);
            fileChooser.setInitialFileName(FileUtils.replaceFileSuffix(FileUtils.getFileNameWithoutPath(mainWindow.getDocument().getFileName()), ""));
            fileChooser.getExtensionFilters().addAll(new FileChooser.ExtensionFilter("GML file", "*.gml"), TextFileFilter.getInstance());

            var file = fileChooser.showSaveDialog(mainWindow.getStage());
            if (file != null) {
                ProgramProperties.put("GMLDir", file.getParentFile());
                try (var w = FileUtils.getOutputWriterPossiblyZIPorGZIP(file.getPath())) {
                    NetworkIO.write(w, mainWindow.getDocument(), graphView);
                } catch (IOException ex) {
                    Messages.error(mainWindow, "Save to GML failed: " + ex.getMessage());
                }
            }

        });
        controller.getExportNetworkGMLMenuItem().disableProperty().bind(disableGraphItems);

        controller.getSaveMenuItem().setOnAction(e -> Save.showSaveDialog(mainWindow));

        controller.getCloseMenuItem().setOnAction(e -> {
            if (MainWindowManager.getInstance().size() > 1 && algorithmsRunning.get() > 0)
                Messages.warning(mainWindow, algorithmsRunning.get() + " computation(s) running, please cancel before closing");
            else {
                graphView.getMoleculeFlowAnimation().setPlaying(false);
                if (SaveBeforeClosingDialog.apply(mainWindow) != SaveBeforeClosingDialog.Result.cancel) {
                    ProgramProperties.put("WindowGeometry", (new WindowGeometry(mainWindow.getStage())).toString());
                    MainWindowManager.getInstance().closeMainWindow(mainWindow);
                }
            }
        });
        controller.getCloseMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0));

        controller.getPageSetupMenuItem().setOnAction(e -> Print.showPageLayout(mainWindow.getStage()));

        controller.getPrintMenuItem().setOnAction(e -> {
			if (printableNode.get() instanceof TextInputControl textInputControl)
				Print.printText(mainWindow.getStage(), textInputControl.getText());
			else
				Print.print(mainWindow.getStage(), printableNode.get());
        });
        controller.getPrintMenuItem().disableProperty().bind(printableNode.isNull());

        controller.getQuitMenuItem().setOnAction(e -> {
            while (MainWindowManager.getInstance().size() > 0) {
                final MainWindow aWindow = (MainWindow) MainWindowManager.getInstance().getMainWindow(MainWindowManager.getInstance().size() - 1);
                if (SaveBeforeClosingDialog.apply(aWindow) == SaveBeforeClosingDialog.Result.cancel || !MainWindowManager.getInstance().closeMainWindow(aWindow))
                    break;
            }
        });

        // cut, copy, paste and undo/redo all implemented by TextArea controls

        controller.getCutMenuItem().setOnAction(e -> {
            if (controller.getInputFoodTextArea().isFocused())
                controller.getInputFoodTextArea().cut();
            else if (controller.getInputTextArea().isFocused())
                controller.getInputTextArea().cut();
        });
        controller.getCutMenuItem().disableProperty().bind((controller.getInputTextArea().focusedProperty().or(controller.getInputFoodTextArea().focusedProperty())).not());

        controller.getClearMenuItem().setOnAction(e -> {
            for (var textArea : List.of(controller.getInputFoodTextArea(), controller.getInputTextArea())) {
                if (textArea.isFocused() && textArea.getSelection().getLength() > 0)
                    textArea.deleteText(textArea.getSelection());
            }
        });
        controller.getClearMenuItem().disableProperty().bind((controller.getInputTextArea().focusedProperty().or(controller.getInputFoodTextArea().focusedProperty())).not());

        controller.getCopyMenuItem().setOnAction(e -> {
            if (controller.getInputFoodTextArea().isFocused())
                controller.getInputFoodTextArea().copy();
            else if (controller.getInputTextArea().isFocused())
                controller.getInputTextArea().copy();
            else {
                var tab = controller.getOutputTabPane().getSelectionModel().getSelectedItem();
                if (tab == controller.getNetworkTab()) {
                    SetupExport.copyNetworkImage(graphView, controller.getNetworkScrollPane().getContent());
                }
                if (tab instanceof TextTab textTab) {
                    var text = textTab.getTextArea().getSelectedText();
                    if (text == null || text.isBlank()) {
                        var system = mainWindow.getDocument().getReactionSystems().get(textTab.getName()); // null, if the tab does not show a reaction system
                        if (system == null || system.size() == 0)
                            text = textTab.getTextArea().getText();
                        else {
                            var w = new StringWriter();
                            try {
                                ModelIO.write(system, w, true, mainWindow.getDocument().getReactionNotation(), mainWindow.getDocument().getArrowNotation());
                                text = w.toString();
                            } catch (IOException ignored) {
                                text = textTab.getTextArea().getText();
                            }
                        }
                    }
                    ClipboardUtils.putString(text);
                }
            }
        });
        controller.getCopyMenuItem().disableProperty().bind((controller.getInputTextArea().focusedProperty().or(controller.getInputFoodTextArea().focusedProperty())
                .or(disableGraphItems.not()).not()));

        controller.getPasteMenuItem().setOnAction(e -> {
            if (false) { // don't paste here because this will lead to double pasting
                if (controller.getInputFoodTextArea().isFocused())
                    controller.getInputFoodTextArea().paste();
                else if (controller.getInputTextArea().isFocused())
                    controller.getInputTextArea().paste();
            }
        });
        controller.getPasteMenuItem().disableProperty().bind((controller.getInputTextArea().focusedProperty().or(controller.getInputFoodTextArea().focusedProperty())).not());

        if (false) {
            controller.getUndoMenuItem().setOnAction(e -> {
            });
            controller.getUndoMenuItem().disableProperty().bind(((controller.getInputTextArea().focusedProperty().and(controller.getInputTextArea().undoableProperty()))
                    .or(controller.getInputFoodTextArea().undoableProperty())).not());

            controller.getRedoMenuItem().setOnAction(e -> {
                if (false) {
                    controller.getInputTextArea().requestFocus();
                    controller.getInputTextArea().redo();
                }
            });
            controller.getRedoMenuItem().disableProperty().bind(((controller.getInputTextArea().focusedProperty().and(controller.getInputTextArea().redoableProperty()))
                    .or(controller.getInputFoodTextArea().undoableProperty())).not());
        } else {
            controller.getUndoMenuItem().disableProperty().bind(new SimpleBooleanProperty(true));
            controller.getRedoMenuItem().disableProperty().bind(new SimpleBooleanProperty(true));
        }

        controller.getComputeNetworkMenuItem().setOnAction(c -> {
            if (controller.getFullGraphRadioMenuItem().getToggleGroup().getSelectedToggle() == null) {
                controller.getFullGraphRadioMenuItem().setSelected(true);
            } else if (VerifyInput.verify(mainWindow)) { // the network is computed for the input as it is now
                ComputeGraph.apply(mainWindow, controller);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getComputeNetworkMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0)
                .or(controller.getInputTextArea().textProperty().isEmpty())
                .or(controller.getInputFoodTextArea().textProperty().isEmpty())
                .or(disableGraphItems));

        disableGraphItems.addListener((c, o, n) -> {
            if (n)
                graphView.getMoleculeFlowAnimation().setPlaying(false);
        });

        controller.getNetworkTab().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty().or(disableGraphItems));
        controller.getNetworkTab().selectedProperty().addListener((v, o, n) -> {
            // only if no network has been set up: one that is still being laid out must not be computed a second time
            if (n && graphView.getReactionGraph().getNumberOfNodes() == 0 && !controller.getComputeNetworkMenuItem().isDisable())
                controller.getComputeNetworkMenuItem().getOnAction().handle(null);
        });

        controller.getRunRAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new MaxRAFAlgorithm(), runningListener, true);
            }
        });
        controller.getRunRAFMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0).or(controller.getInputTextArea().textProperty().isEmpty()));

        controller.getRunStrictlyAutocatalyticRAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new StrictlyAutocatalyticMaxRAFAlgorithm(), runningListener, true);
            }
        });
        controller.getRunStrictlyAutocatalyticRAFMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunMinRAFGeneratingElementMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                var molecules = new TreeSet<MoleculeType>();
                for (var r : mainWindow.getInputReactionSystem().getReactions()) {
                    molecules.addAll(r.getProducts());
                    molecules.addAll(r.getReactants());
                    molecules.addAll(r.getCatalystElements());
                }
                mainWindow.getInputReactionSystem().getFoods().forEach(molecules::remove);

                if (molecules.isEmpty()) {
                    Messages.warning(mainWindow, "No molecule types that are not contained in the food set");
                } else {
                    var moleculeNames = molecules.stream().map(MoleculeType::getName).toList();
                    var targetsDialog = new TargetsDialog(mainWindow.getStage(), moleculeNames);
                    var targetNames = targetsDialog.show();
                    if (!targetNames.isEmpty()) {
                        var algorithm = new MinRAFGeneratingElement();
                        algorithm.numberOfRandomInsertionOrdersProperty().set(targetsDialog.getRandomOrders());
                        for (var name : targetNames) {
                            algorithm.getTargets().add(MoleculeType.valueOf(name));
                        }
                        RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), algorithm, runningListener, true);
                    }
                }
            }
        });
        controller.getRunMinRAFGeneratingElementMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunCAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new MaxCAFAlgorithm(), runningListener, true);
            }
        });
        controller.getRunCAFMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunPseudoRAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new MaxPseudoRAFAlgorithm(), runningListener, true);
            }
        });
        controller.getRunPseudoRAFMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunMinIRAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new MinIRAFHeuristic(), runningListener, true);
            }
        });
        controller.getRunMinIRAFMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunTrivialCAFsAlgorithmMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new TrivialCAFsAlgorithm(), runningListener, true);
            }
        });
        controller.getRunTrivialCAFsAlgorithmMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunTrivialRAFsAlgorithmMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new TrivialRAFsAlgorithm(), runningListener, true);
            }
        });
        controller.getRunTrivialRAFsAlgorithmMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunQuotientRAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new QuotientRAFAlgorithm(), runningListener, true);
            }
        });
        controller.getRunQuotientRAFMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunCoreRAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new CoreRAFAlgorithm(), runningListener, true);
            }
        });
        controller.getRunCoreRAFMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRemoveTrivialRAFsAlgorithmMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new RemoveTrivialRAFsAlgorithm(), runningListener, true);
            }
        });
        controller.getRemoveTrivialRAFsAlgorithmMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getRunMuCAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                if (mainWindow.getInputReactionSystem().isInhibitorsPresent()) {
                    RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new MuCAFAlgorithm(), runningListener, true);
                } else
                    Messages.warning(mainWindow, "Won't run MU CAF algorithm, no inhibitions present");
            }
        });

        controller.getRunMuCAFMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0).or(controller.getInputTextArea().textProperty().isEmpty()));

        controller.getRunURAFMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                if (mainWindow.getInputReactionSystem().isInhibitorsPresent()) {
                    RunAlgorithm.apply(mainWindow, mainWindow.getInputReactionSystem(), new URAFAlgorithm(), runningListener, true);
                } else
                    Messages.warning(mainWindow, "Won't run U RAF algorithm, no inhibitions present");
            }
        });
        controller.getRunURAFMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0).or(controller.getInputTextArea().textProperty().isEmpty()));

        controller.getRunMaxURAFsMenuItem().setOnAction(e -> RunMaxURAFs.apply(mainWindow, runningListener));
        controller.getRunMaxURAFsMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0).or(controller.getInputTextArea().textProperty().isEmpty()));

        controller.getRunMuCAFMultipleTimesMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow)) {
                if (mainWindow.getInputReactionSystem().isInhibitorsPresent()) {
                    RunMuCAFMultipleTimes.apply(mainWindow, controller, runningListener);
                } else
                    Messages.warning(mainWindow, "Won't run MU CAF algorithm, no inhibitions present");
            }
        });
        controller.getRunMuCAFMultipleTimesMenuItem().disableProperty().bind(algorithmsRunning.isNotEqualTo(0).or(controller.getInputTextArea().textProperty().isEmpty()));

        controller.getSpontaneousInRafMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                ComputeNecessarilySpontaneousInRAF.apply(mainWindow, mainWindow.getInputReactionSystem(), controller, runningListener);
        });
        controller.getSpontaneousInRafMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getGreedyGrowMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                GreedilyGrowMaxCAF2MaxRAF.apply(mainWindow, mainWindow.getInputReactionSystem(), runningListener);
        });
        controller.getGreedyGrowMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getReactionDependenciesMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                ComputeReactionDependencies.run(mainWindow);
        });
        controller.getReactionDependenciesMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        controller.getMoleculeDependenciesMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                ComputeMoleculeDependencies.run(mainWindow);
        });
        controller.getMoleculeDependenciesMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        var disableRunProperty = new SimpleBooleanProperty(false);
        disableRunProperty.bind(algorithmsRunning.isNotEqualTo(0).or(controller.getInputTextArea().textProperty().isEmpty()));

        controller.getParsedReactionsTab().disableProperty().bind(controller.getParsedReactionsTextArea().textProperty().isEmpty());

        controller.getAboutMenuItem().setOnAction(e -> SplashScreen.showSplash(Duration.ofMinutes(2)));

		var updaterService = UpdateService.get();
		controller.getCheckForUpdatesMenuItem().setOnAction(e -> updaterService.checkForUpdates(mainWindow.getStage(), Version.HOME_URL, Version.NAME, Version.VERSION));
		controller.getCheckForUpdatesMenuItem().disableProperty().bind(updaterService.disabledProperty().or(MainWindowManager.getInstance().sizeProperty().greaterThan(1)).or(mainWindow.getDocument().dirtyProperty()));


        final DoubleProperty fontSize = new SimpleDoubleProperty(controller.getInputTextArea().getFont().getSize());
        setupFontSizeBindings(controller, tabManager, graphView, fontSize);
        controller.getIncreaseFontSizeMenuItem().setOnAction(e -> fontSize.set(fontSize.get() + 2));

        controller.getDecreaseFontSizeMenuItem().setOnAction(e -> fontSize.set(fontSize.get() - 2));
        controller.getDecreaseFontSizeMenuItem().disableProperty().bind(fontSize.lessThanOrEqualTo(4));

        controller.getLogTextArea().appendText(CatReNet.stopCollectingStdErr());

        controller.getShowUserManualMenuItem().setOnAction(e -> ProgramProperties.getHostServices().showDocument(Version.WEBSITE_URL));

        {
            final ZoomableScrollPane scrollPane = controller.getNetworkScrollPane();
            scrollPane.setMouseScrollZoomFactor(1.05);
            scrollPane.setRequireShiftOrControlToZoom(true);
            // horizontal and vertical scaling are independent in the layered layout and locked together otherwise
            scrollPane.lockAspectRatioProperty().bind(graphView.layoutTypeProperty().isNotEqualTo(ReactionGraphView.LayoutType.Layered));
            scrollPane.setPannable(false);

            scrollPane.setUpdateScaleMethod(() -> {
                final double zoomX = scrollPane.getZoomFactorX();
                final double zoomY = scrollPane.getZoomFactorY();
                for (javafx.scene.Node node : BasicFX.getAllChildrenRecursively(graphView.getWorld().getChildren())) {
                    if (!node.translateXProperty().isBound() && node.getUserData() instanceof NodeView.NodeStyle)
                        node.setTranslateX(node.getTranslateX() * zoomX);
                    if (!node.translateYProperty().isBound() && node.getUserData() instanceof NodeView.NodeStyle)
                        node.setTranslateY(node.getTranslateY() * zoomY);
                }
            });

            final Pane networkPane = controller.getNetworkPane();
            networkPane.getChildren().add(graphView.getWorld());

            networkPane.setOnContextMenuRequested(e -> controller.getNetworkTabContextMenu().show(networkPane, e.getScreenX(), e.getScreenY()));

            networkPane.minWidthProperty().bind(Bindings.createDoubleBinding(() ->
                    scrollPane.getViewportBounds().getWidth(), scrollPane.viewportBoundsProperty()).subtract(20));
            networkPane.minHeightProperty().bind(Bindings.createDoubleBinding(() ->
                    scrollPane.getViewportBounds().getHeight(), scrollPane.viewportBoundsProperty()).subtract(20));

            final var networkTabNotShowing = controller.getOutputTabPane().getSelectionModel().selectedItemProperty().isNotEqualTo(controller.getNetworkTab());

            // in the layered layout, the two directions are scaled independently, otherwise the scroll pane locks them together
            controller.getZoomInHorizontallyMenuItem().setOnAction(c -> scrollPane.zoomBy(1.2, 1));
            controller.getZoomInHorizontallyMenuItem().disableProperty().bind(networkTabNotShowing);
            controller.getZoomOutHorizontallyMenuItem().setOnAction(c -> scrollPane.zoomBy(1 / 1.2, 1));
            controller.getZoomOutHorizontallyMenuItem().disableProperty().bind(networkTabNotShowing);
            controller.getZoomInVerticallyMenuItem().setOnAction(c -> scrollPane.zoomBy(1, 1.2));
            controller.getZoomInVerticallyMenuItem().disableProperty().bind(networkTabNotShowing);
            controller.getZoomOutVerticallyMenuItem().setOnAction(c -> scrollPane.zoomBy(1, 1 / 1.2));
            controller.getZoomOutVerticallyMenuItem().disableProperty().bind(networkTabNotShowing);

            controller.getZoomToFitMenuItem().setOnAction(c -> zoomToFit(scrollPane, graphView));
            controller.getZoomToFitMenuItem().disableProperty().bind(networkTabNotShowing);

            // controller.getStatusFlowPane().prefHeightProperty().addListener((c,o,n)->System.err.println("PH changed: "+o+" -> "+n));
            // controller.getStatusFlowPane().heightProperty().addListener((c,o,n)->System.err.println("H changed: "+o+" -> "+n));

            networkPane.focusedProperty().addListener((c, o, n) -> {
                if (n)
                    printableNode.set(scrollPane.getContent());
            });
            controller.getNetworkTab().selectedProperty().addListener((c, o, n) -> {
                if (n)
                    printableNode.set(scrollPane.getContent());
            });

            networkPane.setOnMousePressed(e -> {
                    graphView.getNodeSelection().clearSelection();
                    graphView.getEdgeSelection().clearSelection();
            });

            // the animation takes the catalysts of a reaction from the catalyst edges that are drawn. So it is not available
            // while catalyst edges or the formal food item are suppressed: reactions would then run as if not catalyzed
            final var disableAnimation = disableFullGraphItems.or(graphView.getMoleculeFlowAnimation().playingProperty())
                    .or(graphView.suppressCatalystEdgesProperty()).or(graphView.suppressFormalFoodProperty());

            // when the animation stops, for whatever reason, no animation item stays checked
            graphView.getMoleculeFlowAnimation().playingProperty().addListener((c, o, n) -> {
                if (!n) {
                    controller.getAnimateCAFCheckMenuItem().setSelected(false);
                    controller.getAnimateRAFCheckMenuItem().setSelected(false);
                    controller.getAnimateMaxRAFCheckMenuItem().setSelected(false);
                }
            });

            controller.getAnimateCAFCheckMenuItem().selectedProperty().addListener((c, o, n) -> {
                if (n) {
                    controller.getAnimateRAFCheckMenuItem().setSelected(false);
                    controller.getAnimateMaxRAFCheckMenuItem().setSelected(false);
                    graphView.getMoleculeFlowAnimation().setModel(MoleculeFlowAnimation.Model.MaxCAF);
                    graphView.getMoleculeFlowAnimation().setPlaying(true);
                } else {
                    graphView.getMoleculeFlowAnimation().setPlaying(false);
                }
            });
            controller.getAnimateCAFCheckMenuItem().disableProperty().bind(disableAnimation);

            controller.getAnimateRAFCheckMenuItem().selectedProperty().addListener((c, o, n) -> {
                if (n) {
                    controller.getAnimateCAFCheckMenuItem().setSelected(false);
                    controller.getAnimateMaxRAFCheckMenuItem().setSelected(false);
                    graphView.getMoleculeFlowAnimation().setModel(MoleculeFlowAnimation.Model.MaxRAF);
                    graphView.getMoleculeFlowAnimation().setPlaying(true);
                } else {
                    graphView.getMoleculeFlowAnimation().setPlaying(false);
                }
            });
            controller.getAnimateRAFCheckMenuItem().disableProperty().bind(disableAnimation);

            controller.getAnimateMaxRAFCheckMenuItem().selectedProperty().addListener((c, o, n) -> {
                if (n) {
                    controller.getAnimateCAFCheckMenuItem().setSelected(false);
                    controller.getAnimateRAFCheckMenuItem().setSelected(false);
                    graphView.getMoleculeFlowAnimation().setModel(MoleculeFlowAnimation.Model.MaxPseudoRAF);
                    graphView.getMoleculeFlowAnimation().setPlaying(true);
                } else {
                    graphView.getMoleculeFlowAnimation().setPlaying(false);
                }
            });
            controller.getAnimateMaxRAFCheckMenuItem().disableProperty().bind(disableAnimation);

            controller.getStopAnimationMenuItem().setOnAction(e -> {
                graphView.getMoleculeFlowAnimation().setPlaying(false);
                controller.getSelectAllMenuItem().getOnAction().handle(null);
                controller.getSelectNoneMenuItem().getOnAction().handle(null);
                controller.getAnimateCAFCheckMenuItem().setSelected(false);
                controller.getAnimateRAFCheckMenuItem().setSelected(false);
                controller.getAnimateMaxRAFCheckMenuItem().setSelected(false);
            });
            controller.getStopAnimationMenuItem().disableProperty().bind(graphView.getMoleculeFlowAnimation().playingProperty().not());

            controller.getStopAnimationButton().setVisible(false);
            controller.getStopAnimationButton().setOnAction(controller.getStopAnimationMenuItem().getOnAction());
            controller.getStopAnimationButton().disableProperty().bind(graphView.getMoleculeFlowAnimation().playingProperty().not());
            controller.getStopAnimationButton().visibleProperty().bind(graphView.getMoleculeFlowAnimation().playingProperty());

            controller.getAnimateNetworkMenuButton().disableProperty().bind(graphView.getMoleculeFlowAnimation().playingProperty());
            graphView.getMoleculeFlowAnimation().animateInhibitionsProperty().bind(controller.getAnimateInhibitionsMenuItem().selectedProperty());
            controller.getAnimateInhibitionsMenuItem().disableProperty().bind(mainWindow.getInputReactionSystem().inhibitorsPresentProperty().not());

            controller.getMoveLabelsMenuItem().setSelected(graphView.getMoleculeFlowAnimation().isMoveLabels());
            controller.getMoveLabelsMenuItem().selectedProperty().bindBidirectional(graphView.getMoleculeFlowAnimation().moveLabelsProperty());
            controller.getMoveLabelsMenuItem().disableProperty().bind(disableFullGraphItems);

            controller.getUseColorsMenuItem().setSelected(graphView.getMoleculeFlowAnimation().isMultiColorMovingParts());
            controller.getUseColorsMenuItem().selectedProperty().bindBidirectional(graphView.getMoleculeFlowAnimation().multiColorMovingPartsProperty());
            controller.getUseColorsMenuItem().disableProperty().bind(disableFullGraphItems);
        }
        SelectionBindings.setup(mainWindow, controller);

        controller.getShowNodeLabels().setOnAction(e -> ShowHideNodeLabels.apply(graphView));
        controller.getShowNodeLabels().disableProperty().bind(disableGraphItems);
        if (mainWindow.getStage() != null)
            BasicFX.setupFullScreenMenuSupport(mainWindow.getStage(), controller.getFullScreenMenuItem());

        final var noGraphTypeSet = new RadioMenuItem();
        final var graphTypeButtonGroup = new ToggleGroup();
        graphTypeButtonGroup.getToggles().addAll(controller.getFullGraphRadioMenuItem(), controller.getReactantAssociationRadioMenuItem(), controller.getAssociationGraphRadioMenuItem(),
                controller.getReactionDependencyGraphRadioMenuItem(), controller.getMoleculeDependencyGraphRadioMenuItem(),
                controller.getReactionsStratificationNetworkRadioItem(),
                controller.getReactionsRequiredMoleculesStratificationNetworkMenuItem(),
                controller.getReactionsAllMoleculesStratificationNetworkRadioItem(),
                controller.getReactionPrecedenceNetworkRadioMenuItem(), noGraphTypeSet);

        graphTypeButtonGroup.selectToggle(new RadioMenuItem());

        controller.getGraphTypeLabel().setText("");
        graphView.graphTypeProperty().addListener((c, o, n) -> controller.getGraphTypeLabel().setText(StringUtils.capitalizeFirstLetter(StringUtils.fromCamelCase(n.name()))));

        controller.getFullGraphRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.fullNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
                }
        );
        controller.getFullGraphRadioMenuItem().disableProperty().bind(disableRunProperty
                .or(mainWindow.getReactionGraphView().getMoleculeFlowAnimation().playingProperty()).or(disableGraphItems));

        controller.getReactionDependencyGraphRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.reactionDependencyNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getReactionDependencyGraphRadioMenuItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty()
                .or(mainWindow.getDocument().reactionDependencyNetworkProperty().isNull()).or(disableGraphItems));

        controller.getMoleculeDependencyGraphRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.moleculeDependencyNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getMoleculeDependencyGraphRadioMenuItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty()
                .or(mainWindow.getDocument().moleculeDependencyNetworkProperty().isNull()).or(disableGraphItems));

        controller.getAssociationGraphRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.associationNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getAssociationGraphRadioMenuItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty().or(disableGraphItems));

        controller.getReactantAssociationRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.reactantAssociationNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getReactantAssociationRadioMenuItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty().or(disableGraphItems));

        controller.getReactionsStratificationNetworkRadioItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.reactionStratificationNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getReactionsStratificationNetworkRadioItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty().or(disableGraphItems));

        controller.getReactionsRequiredMoleculesStratificationNetworkMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.reactionRequiredMoleculesStratificationNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getReactionsRequiredMoleculesStratificationNetworkMenuItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty().or(disableGraphItems));

        controller.getReactionsAllMoleculesStratificationNetworkRadioItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.reactionAllMoleculesStratificationNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getReactionsAllMoleculesStratificationNetworkRadioItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty().or(disableGraphItems));

        controller.getReactionPrecedenceNetworkRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
            if (n) {
                graphView.setGraphType(ReactionGraphView.Type.reactionPrecendenceNetwork);
                controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
            }
        });
        controller.getReactionPrecedenceNetworkRadioMenuItem().disableProperty().bind(controller.getFullGraphRadioMenuItem().disableProperty().or(disableGraphItems));



        controller.getSuppressCatalystEdgesMenuItem().selectedProperty().addListener((c, o, n) -> {
            graphView.setSuppressCatalystEdges(n);
            controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
        });
        controller.getSuppressCatalystEdgesMenuItem().disableProperty().bind(disableFullGraphItems.or(disableGraphItems));

        controller.getSuppressFormalFoodMenuItem().selectedProperty().addListener((c, o, n) -> {
            graphView.setSuppressFormalFood(n);
            controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
        });
        controller.getSuppressFormalFoodMenuItem().disableProperty().bind(controller.getSuppressCatalystEdgesMenuItem().selectedProperty()
                .or(Bindings.createBooleanBinding(() -> !mainWindow.getInputReactionSystem().getFoods().contains(FORMAL_FOOD), mainWindow.getInputReactionSystem().getFoods())).or(disableGraphItems));


        controller.getUseMultiCopyFoodNodesMenuItem().selectedProperty().addListener((c, o, n) ->
        {
            graphView.setUseMultiCopyFoodNodes(n);
            controller.getNetworkTab().getTabPane().getSelectionModel().select(controller.getNetworkTab());
        });
        controller.getUseMultiCopyFoodNodesMenuItem().disableProperty().bind(disableFullGraphItems.or(disableGraphItems));

        { // the two layout items form a toggle group (see FXML), keep them in sync with the view
            final Runnable selectLayoutItem = () -> {
                controller.getForceDirectedLayoutRadioMenuItem().setSelected(graphView.getLayoutType() == ReactionGraphView.LayoutType.ForceDirected);
                controller.getLayeredLayoutRadioMenuItem().setSelected(graphView.getLayoutType() == ReactionGraphView.LayoutType.Layered);
            };
            selectLayoutItem.run();
            graphView.layoutTypeProperty().addListener(c -> selectLayoutItem.run());
            controller.getForceDirectedLayoutRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
                if (n)
                    graphView.setLayoutType(ReactionGraphView.LayoutType.ForceDirected);
            });
            controller.getLayeredLayoutRadioMenuItem().selectedProperty().addListener((c, o, n) -> {
                if (n)
                    graphView.setLayoutType(ReactionGraphView.LayoutType.Layered);
            });
            controller.getForceDirectedLayoutRadioMenuItem().disableProperty().bind(disableGraphItems);
            controller.getLayeredLayoutRadioMenuItem().disableProperty().bind(disableGraphItems);
        }

        controller.getGraphEmbedderIterationsMenuItem().setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog("" + graphView.getEmbeddingIterations());
            dialog.setTitle("Network Embedder Iterations Input");
            dialog.setHeaderText("Network Embedder Iterations Input");
            dialog.setContentText("Please enter number of iterations:");
            dialog.getEditor().textProperty().addListener((c, o, n) -> {
                if (!n.matches("\\d*"))
                    ((StringProperty) c).set(o);
            });

            final Optional<String> result = dialog.showAndWait();
            if (result.isPresent() && NumberUtils.isInteger(result.get())) {
                graphView.setEmbeddingIterations(Math.max(10, NumberUtils.parseInt(result.get())));
            }
        });
        controller.getGraphEmbedderIterationsMenuItem().disableProperty().bind(disableGraphItems);

        controller.getComputeImportanceCheckMenuItem().setSelected(computeImportance); // this is a program-run parameter
        controller.getComputeImportanceCheckMenuItem().selectedProperty().addListener((c, o, n) -> computeImportance = n);
        controller.getComputeImportanceCheckMenuItem().disableProperty().bind(controller.getRunRAFMenuItem().disableProperty());

        mainWindow.getInputReactionSystem().sizeProperty().addListener((c, o, n) -> controller.getInputReactionsSizeLabel().setText(String.format("%,d", n.intValue())));
        mainWindow.getInputReactionSystem().foodSizeProperty().addListener((c, o, n) -> {
            if (mainWindow.getInputReactionSystem().getFoods().contains(MoleculeType.valueOf("$")))
                controller.getInputFoodSizeLabel().setText(String.format("%,d (plus the formal item '$')", n.intValue() - 1));
            else
                controller.getInputFoodSizeLabel().setText(String.format("%,d", n.intValue()));
        });

        controller.getUseDarkThemeCheckMenuItem().selectedProperty().bindBidirectional(MainWindowManager.useDarkThemeProperty());

        SetupFind.apply(mainWindow);
        SetupExport.apply(mainWindow);

        selectLogTab(controller);

		controller.getClearLogMenuItem().setOnAction(e -> controller.getLogTextArea().clear());
		controller.getClearLogMenuItem().disableProperty().bind(controller.getLogTextArea().lengthProperty().isEqualTo(0));

        controller.getListFoodMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                reportList(mainWindow.getInputReactionSystem(), "Food", controller);
        });
        controller.getListFoodMenuItem().disableProperty().bind(disableRunProperty);

        controller.getListReactionsMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                reportList(mainWindow.getInputReactionSystem(), "Reactions", controller);
        });
        controller.getListReactionsMenuItem().disableProperty().bind(disableRunProperty);
        controller.getListReactantsMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                reportList(mainWindow.getInputReactionSystem(), "Reactants", controller);
        });
        controller.getListReactantsMenuItem().disableProperty().bind(disableRunProperty);
        controller.getListProductsMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                reportList(mainWindow.getInputReactionSystem(), "Products", controller);
        });
        controller.getListProductsMenuItem().disableProperty().bind(disableRunProperty);
        controller.getListCatalystsMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                reportList(mainWindow.getInputReactionSystem(), "Catalysts", controller);
        });
        controller.getListCatalystsMenuItem().disableProperty().bind(disableRunProperty);
        controller.getListInhibitorsMenuItem().setOnAction(e -> {
            if (VerifyInput.verify(mainWindow))
                reportList(mainWindow.getInputReactionSystem(), "Inhibitors", controller);
        });
        controller.getListInhibitorsMenuItem().disableProperty().bind(disableRunProperty);

        controller.getStratifyReactionsAndMoleculesMenuItem().setOnAction(e -> {
            if (!VerifyInput.verify(mainWindow))
                return;
            var text = Stratification.report(mainWindow.getInputReactionSystem());
            controller.getLogTextArea().setText(controller.getLogTextArea().getText() + "\n" + text);
            selectLogTab(controller);
            Platform.runLater(() -> controller.getLogTextArea().setScrollTop(Double.MAX_VALUE));
        });

        controller.getUndoFoodButton().disableProperty().bind(controller.getInputFoodTextArea().undoableProperty().not());
        controller.getRedoFoodButton().disableProperty().bind(controller.getInputFoodTextArea().redoableProperty().not());
        controller.getUndoFoodButton().setOnAction(e -> controller.getInputFoodTextArea().undo());
        controller.getRedoFoodButton().setOnAction(e -> controller.getInputFoodTextArea().redo());

        controller.getUndoReactionsButton().disableProperty().bind(controller.getInputTextArea().undoableProperty().not());
        controller.getRedoReactionsButton().disableProperty().bind(controller.getInputTextArea().redoableProperty().not());
        controller.getUndoReactionsButton().setOnAction(e -> controller.getInputTextArea().undo());
        controller.getRedoReactionsButton().setOnAction(e -> controller.getInputTextArea().redo());

        { // show or hide the input sidebar, the left part of the main split pane, remembering its width
            final var mainSplitPane = controller.getMainSplitPane();
            final var sideBarWidth = new SimpleDoubleProperty(this, "sideBarWidth", 250.0);
            ProgramProperties.track(sideBarWidth, 250.0);
            final var changing = new SimpleBooleanProperty(false); // guards against the button and the divider updating each other in a loop
            final var positioned = new SimpleBooleanProperty(false); // set once the remembered width has been applied, so that the initial layout does not overwrite it

            controller.getShowSideBarButton().setSelected(true);
            controller.getShowSideBarButton().selectedProperty().addListener((v, o, n) -> {
                if (!changing.get() && mainSplitPane.getWidth() > 0) {
                    changing.set(true);
                    try {
                        if (n) {
                            mainSplitPane.setDividerPositions(Math.min(0.9, Math.max(150, sideBarWidth.get()) / mainSplitPane.getWidth()));
                        } else {
                            var width = mainSplitPane.getDividerPositions()[0] * mainSplitPane.getWidth();
                            if (width > 0)
                                sideBarWidth.set(width);
                            mainSplitPane.setDividerPositions(0.0);
                        }
                    } finally {
                        changing.set(false);
                    }
                }
            });
            mainSplitPane.getDividers().get(0).positionProperty().addListener((v, o, n) -> { // dragging the divider shut or open updates the button and the remembered width
                if (!changing.get()) {
                    changing.set(true);
                    try {
                        var open = (n.doubleValue() >= 0.05);
                        if (open && positioned.get() && mainSplitPane.getWidth() > 0)
                            sideBarWidth.set(n.doubleValue() * mainSplitPane.getWidth());
                        controller.getShowSideBarButton().setSelected(open);
                    } finally {
                        changing.set(false);
                    }
                }
            });
            Platform.runLater(() -> {
                if (mainSplitPane.getWidth() > 0)
                    mainSplitPane.setDividerPositions(Math.min(0.9, Math.max(150, sideBarWidth.get()) / mainSplitPane.getWidth()));
                positioned.set(true);
            });
        }

        {
            var settings = new SettingsView(mainWindow);
            var translate = new TranslateTransition(javafx.util.Duration.seconds(0.5), settings.getRoot());

            DraggableUtils.setupDragMouseTranslate(settings.getRoot());

            var translateX = new SimpleDoubleProperty(0.0);
            var translateY = new SimpleDoubleProperty(0.0);

            controller.getSettingsButton().selectedProperty().addListener((v, o, n) -> {
                if (n) {
                    AnchorPane.setLeftAnchor(settings.getRoot(), 5.0);
                    AnchorPane.setTopAnchor(settings.getRoot(), 45.0);
                    controller.getInnerAnchorPane().getChildren().add(settings.getRoot());
                    translate.setFromX(-450);
                    translate.setToX(translateX.get());
                    translate.setToY(translateY.get());
                    translate.setOnFinished(e -> {
                    });
                } else {
                    translateX.set(settings.getRoot().getTranslateX());
                    translateY.set(settings.getRoot().getTranslateY());
                    translate.setFromX(translateX.get());
                    translate.setToX(-450);
                    translate.setToY(0);
                    translate.setOnFinished(e -> controller.getInnerAnchorPane().getChildren().remove(settings.getRoot()));
                }
                translate.play();
            });
            controller.getSettingsButton().disableProperty().bind(translate.statusProperty().isEqualTo(Animation.Status.RUNNING));

            settings.getController().getTitledPane().setOnMouseClicked(e -> {
                if (e.getClickCount() > 1) {
                    controller.getSettingsButton().setSelected(false);
                    e.consume();
                }
            });
        }

        controller.getImportButton().setOnAction(e -> openString(ClipboardUtils.getTextFilesContentOrString()));
        controller.getImportButton().disableProperty().bind(ClipboardUtils.hasStringProperty().not().and(ClipboardUtils.hasFilesProperty().not()));

        SwipeUtils.setConsumeSwipes(controller.getRootPane());
        SwipeUtils.setConsumeSwipes(controller.getLogTab().getContent());
        SwipeUtils.setConsumeSwipes(controller.getNetworkTab().getContent());

        if (additionalCommonMenuSetup != null)
            additionalCommonMenuSetup.accept(mainWindow);
    }

    public static void selectLogTab(MainWindowController controller) {
        Platform.runLater(() -> controller.getLogTab().getTabPane().getSelectionModel().select(controller.getLogTab()));
    }

    private static void setupFontSizeBindings(MainWindowController controller, TabManager tabManager, ReactionGraphView graphView, DoubleProperty fontSize) {
        fontSize.addListener((c, o, n) -> {
            final var style = String.format("-fx-font-size: %.1f", n.doubleValue());

            graphView.setFontSize(n.doubleValue());
            graphView.setNodeLabelStyle(style);

            controller.getInputTextArea().setStyle(style);
            controller.getInputFoodTextArea().setStyle(style);
            controller.getParsedReactionsTextArea().setStyle(style);
            controller.getLogTextArea().setStyle(style);

            for (TextTab textTab : tabManager.textTabs()) {
                textTab.getTextArea().setStyle(style);
            }
        });
    }

    private static ChangeListener<Boolean> textAreaFocusChangeListener(MainWindowController controller, ObjectProperty<Node> printableNode, TextArea textArea) {
        return (c, o, n) -> {
            if (n)
                printableNode.set(textArea);
        };
    }

    public static void reportList(ReactionSystem reactionSystem, String what, MainWindowController controller) {
        var textArea = controller.getLogTextArea();
        var lines = new ArrayList<String>();
        switch (what) {
            case "Food" -> {
                for (var molecule : reactionSystem.getFoods()) {
                    lines.add(molecule.getName());
                }
            }
            case "Reactions" -> {
                for (var reaction : reactionSystem.getReactions()) {
                    lines.add(reaction.getName());
                }
            }
            case "Reactants" -> {
                var set = new TreeSet<MoleculeType>();
                for (var reaction : reactionSystem.getReactions()) {
                    switch (reaction.getDirection()) {
                        case forward -> set.addAll(reaction.getReactants());
                        case reverse -> set.addAll(reaction.getProducts());
                        case both -> {
                            set.addAll(reaction.getReactants());
                            set.addAll(reaction.getProducts());
                        }
                    }
                }
                for (var molecule : set) {
                    lines.add(molecule.getName());
                }
            }
            case "Products" -> {
                var set = new TreeSet<MoleculeType>();
                for (var reaction : reactionSystem.getReactions()) {
                    switch (reaction.getDirection()) {
                        case forward -> set.addAll(reaction.getProducts());
                        case reverse -> set.addAll(reaction.getReactants());
                        case both -> {
                            set.addAll(reaction.getProducts());
                            set.addAll(reaction.getReactants());
                        }
                    }
                }
                for (var molecule : set) {
                    lines.add(molecule.getName());
                }
            }
            case "Catalysts" -> {
                var set = new TreeSet<MoleculeType>();
                for (var reaction : reactionSystem.getReactions()) {
                    set.addAll(reaction.getCatalystElements());
                }
                for (var molecule : set) {
                    lines.add(molecule.getName());
                }
            }
            case "Inhibitors" -> {
                var set = new TreeSet<MoleculeType>();
                for (var molecule : reactionSystem.getReactions()) {
                    set.addAll(molecule.getInhibitions());
                }
                for (var molecule : set) {
                    lines.add(molecule.getName());
                }
            }
        }
        textArea.setText(textArea.getText() + "%n%nList %s (%,d):%n".formatted(what, lines.size()) + StringUtils.toString(lines, "\n"));
        selectLogTab(controller);
        Platform.runLater(() -> textArea.setScrollTop(Double.MAX_VALUE));

    }

	/**
	 * opens text, such as the content of the clipboard, as a new untitled document. Nothing is written to disk
	 */
	public static void openString(String string) {
		if (string != null && !string.isBlank())
			(new FileOpener()).accept(FileUtils.PREFIX_TO_INDICATE_TO_PARSE_FILENAME_STRING + string, "Untitled.crs", null);
	}

    private Consumer<MainWindow> additionalCommonMenuSetup = null;

    public void setAdditionalCommonMenuSetup(Consumer<MainWindow> additionalCommonMenuSetup) {
        this.additionalCommonMenuSetup = additionalCommonMenuSetup;
    }

    /**
     * scales the network so that the whole drawing, including labels, fits into the viewport. In the layered layout,
     * the two directions are fitted independently, otherwise both are scaled by the same factor. Scaling moves the
     * node centers but does not change the size of labels, so the space that labels and arrow heads take up beyond
     * the node centers is subtracted from the viewport before computing the factor
     */
    private static void zoomToFit(ZoomableScrollPane scrollPane, ReactionGraphView graphView) {
        final var margin = 20.0;
        if (graphView.isEmpty())
            return; // nothing drawn (yet): there are no node views to measure
        final var viewport = scrollPane.getViewportBounds();
        final var bounds = graphView.getWorld().getBoundsInLocal(); // all of the drawing
        if (viewport.getWidth() <= 2 * margin || viewport.getHeight() <= 2 * margin || bounds.isEmpty())
            return;
        final var centers = graphView.getBBox(); // node centers only, this is what scaling changes
        var factorX = fitFactor(viewport.getWidth() - 2 * margin, bounds.getWidth(), centers.getWidth());
        var factorY = fitFactor(viewport.getHeight() - 2 * margin, bounds.getHeight(), centers.getHeight());
        if (scrollPane.isLockAspectRatio()) {
            final var factor = Math.min(factorX, factorY);
            factorX = factor;
            factorY = factor;
        }
        scrollPane.zoomBy(factorX, factorY);
        scrollPane.setHvalue(0.5);
        scrollPane.setVvalue(0.5);
    }

    /**
     * the factor by which the node centers must be scaled so that the drawing fills the available length: the part of
     * the drawing that lies beyond the node centers keeps its size. If that part alone takes up most of the available
     * length, a quarter of the length is used for the centers, so that the network is not collapsed
     *
     * @param available the length available for the drawing
     * @param drawing   the current length of the drawing
     * @param centers   the current length of the bounding box of the node centers
     * @return the factor to scale the node centers by
     */
    private static double fitFactor(double available, double drawing, double centers) {
        if (centers < 1)
            return 1; // all nodes on a line, nothing to scale
        final var beyondCenters = Math.max(0, drawing - centers);
        final var target = Math.max(0.25 * available, available - beyondCenters);
        return target / centers;
    }
}
