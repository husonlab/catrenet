/*
 *  MainWindowController.java Copyright (C) 2024 Daniel H. Huson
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

import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.KeyCharacterCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.*;
import jloda.fx.control.SplittableTabPane;
import jloda.fx.control.ZoomableScrollPane;
import jloda.fx.icons.MaterialIcons;
import jloda.fx.util.BasicFX;
import jloda.fx.util.ProgramProperties;
import jloda.fx.util.RunAfterAWhile;
import jloda.fx.window.NotificationManager;

import java.util.ArrayList;

public class MainWindowController {
	@FXML
	private MenuItem aboutMenuItem;

	@FXML
	private MenuItem showUserManualMenuItem;

	@FXML
	private Menu algorithmMenu;

	@FXML
	private CheckMenuItem animateCAFCheckMenuItem;

	@FXML
	private CheckMenuItem animateInhibitionsMenuItem;

	@FXML
	private CheckMenuItem animateMaxRAFCheckMenuItem;

	@FXML
	private Menu animateMenu;

	@FXML
	private MenuButton animateNetworkMenuButton;

	@FXML
	private CheckMenuItem animateRAFCheckMenuItem;

	@FXML
	private RadioMenuItem associationGraphRadioMenuItem;

	@FXML
	private MenuItem checkForUpdatesMenuItem;

	@FXML
	private MenuItem clearMenuItem;

	@FXML
	private MenuItem closeMenuItem;

	@FXML
	private CheckMenuItem computeImportanceCheckMenuItem;

	@FXML
	private MenuButton computeNetworkMenuButton;

	@FXML
	private MenuItem computeNetworkMenuItem;

	@FXML
	private MenuItem copyExportMenuItem;

	@FXML
	private MenuItem copyMenuItem;

	@FXML
	private MenuItem copyNetworkContextMenuItem;

	@FXML
	private MenuItem cutMenuItem;

	@FXML
	private Button decreaseFontButton;

	@FXML
	private MenuItem decreaseFontSizeMenuItem;

	@FXML
	private Menu editMenu;

	@FXML
	private MenuItem exportExportMenuItem;

	@FXML
	private MenuItem exportListOfReactionsMenuItem;

	@FXML
	private MenuItem exportNetworkGMLMenuItem;

	@FXML
	private Menu exportMenu;

	@FXML
	private MenuButton exportMenuButton;

	@FXML
	private MenuItem exportSelectedNodesMenuItem;

	@FXML
	private Menu fileMenu;

	@FXML
	private MenuItem findAgainMenuItem;

	@FXML
	private ToggleButton findButton;

	@FXML
	private ToggleButton findFoodTextToggleButton;

	@FXML
	private MenuItem findMenuItem;

	@FXML
	private ToggleButton findReactionsTextToggleButton;

	@FXML
	private VBox foodInputVBox;

	@FXML
	private RadioMenuItem fullGraphRadioMenuItem;

	@FXML
	private MenuItem fullScreenMenuItem;

	@FXML
	private MenuItem graphEmbedderIterationsMenuItem;

	@FXML
	private Label graphTypeLabel;

	@FXML
	private MenuItem greedyGrowMenuItem;

	@FXML
	private MenuItem importMenuItem;

	@FXML
	private Button inceaseFontButton;

	@FXML
	private MenuItem increaseFontSizeMenuItem;

	@FXML
	private Label inputFoodSizeLabel;

	@FXML
	private TextArea inputFoodTextArea;

	@FXML
	private Label inputReactionsSizeLabel;

	@FXML
	private SplitPane inputSplitPane;

	@FXML
	private TextArea inputTextArea;

	@FXML
	private MenuItem listCatalystsMenuItem;

	@FXML
	private MenuItem clearLogMenuItem;

	@FXML
	private MenuItem listFoodMenuItem;

	@FXML
	private MenuItem listInhibitorsMenuItem;

	@FXML
	private Menu listMenu;

	@FXML
	private MenuButton listMenuButton;

	@FXML
	private MenuItem listProductsMenuItem;

	@FXML
	private MenuItem listReactantsMenuItem;

	@FXML
	private MenuItem listReactionsMenuItem;

	@FXML
	private Tab logTab;

	@FXML
	private TextArea logTextArea;

	@FXML
	private SplitPane mainSplitPane;

	@FXML
	private ToolBar mainToolBar;

	@FXML
	private Label memoryUsageLabel;

	@FXML
	private MenuBar menuBar;

	@FXML
	private MenuItem moleculeDependenciesMenuItem;

	@FXML
	private RadioMenuItem moleculeDependencyGraphRadioMenuItem;

	@FXML
	private CheckMenuItem moveLabelsMenuItem;

	@FXML
	private BorderPane networkBorderPane;

	@FXML
	private ContextMenu networkContextMenu;

	@FXML
	private Menu networkMenu;

	@FXML
	private StackPane networkPane;

	@FXML
	private AnchorPane networkCopyPane;

	@FXML
	private Tab networkTab;

	@FXML
	private VBox networkVBox;

	@FXML
	private MenuItem newMenuItem;

	@FXML
	private MenuItem newPolymerModelMenuItem;

	@FXML
	private MenuItem newRecentFileMenuItem;

	@FXML
	private MenuItem newPolymerModelRecentFileMenuItem;

	@FXML
	private MenuItem openMenuItem;

	@FXML
	private Menu openExampleMenu;

	@FXML
	private MenuItem openRecentFileMenuItem;

	@FXML
	private StackPane outputPane;

	@FXML
	private TabPane outputTabPane;

	@FXML
	private MenuItem pageSetupMenuItem;

	@FXML
	private Tab parsedReactionsTab;

	@FXML
	private TextArea parsedReactionsTextArea;

	@FXML
	private MenuItem pasteMenuItem;

	@FXML
	private MenuItem printMenuItem;

	@FXML
	private MenuItem quitMenuItem;

	@FXML
	private RadioMenuItem reactantAssociationRadioMenuItem;

	@FXML
	private MenuItem reactionDependenciesMenuItem;

	@FXML
	private RadioMenuItem reactionDependencyGraphRadioMenuItem;

	@FXML
	private VBox reactionsInputVBox;

	@FXML
	private Menu recentFilesMenu;

	@FXML
	private MenuButton fileMenuButton;

	@FXML
	private MenuItem redoMenuItem;

	@FXML
	private MenuItem removeTrivialRAFsAlgorithmMenuItem;

	@FXML
	private MenuItem runCAFMenuItem;

	@FXML
	private MenuItem runCoreRAFMenuItem;

	@FXML
	private MenuButton runMenuButton;

	@FXML
	private MenuItem runMinIRAFMenuItem;

	@FXML
	private MenuItem runMinRAFGeneratingElementMenuItem;

	@FXML
	private MenuItem runMuCAFMenuItem;

	@FXML
	private MenuItem runMuCAFMultipleTimesMenuItem;

	@FXML
	private MenuItem runPseudoRAFMenuItem;

	@FXML
	private MenuItem runQuotientRAFMenuItem;

	@FXML
	private MenuItem runRAFMenuItem;

	@FXML
	private MenuItem runStrictlyAutocatalyticRAFMenuItem;

	@FXML
	private MenuItem runTrivialCAFsAlgorithmMenuItem;

	@FXML
	private MenuItem runTrivialRAFsAlgorithmMenuItem;

	@FXML
	private MenuItem runURAFMenuItem;

	@FXML
	private MenuItem runMaxURAFsMenuItem;

	@FXML
	private MenuItem saveMenuItem;

	@FXML
	private MenuItem selectAllMenuItem;

	@FXML
	private MenuItem selectConnectedComponentMenuItem;

	@FXML
	private MenuItem selectForwardNodesMenuItem;

	@FXML
	private MenuItem selectEdgesMenuItem;

	@FXML
	private MenuItem selectFoodMenuItem;

	@FXML
	private MenuItem selectFromPreviousWindowMenuItem;

	@FXML
	private MenuItem selectInvertedMenuItem;

	@FXML
	private Menu selectMenu;

	@FXML
	private MenuItem selectMoleculesMenuItem;

	@FXML
	private MenuButton selectNetworkMenuButton;

	@FXML
	private MenuItem selectNodesMenuItem;

	@FXML
	private MenuItem selectNoneMenuItem;

	@FXML
	private Menu selectReactionSystemMenu;

	@FXML
	private MenuItem selectReactionsMenuItem;


	@FXML
	private MenuItem showNodeLabels;

	@FXML
	private ToggleButton settingsButton;

	@FXML
	private ToggleButton showSideBarButton;

	@FXML
	private MenuItem spontaneousInRafMenuItem;

	@FXML
	private FlowPane bottomFlowPane;

	@FXML
	private Button stopAnimationButton;

	@FXML
	private MenuItem stopAnimationMenuItem;

	@FXML
	private CheckMenuItem suppressCatalystEdgesMenuItem;

	@FXML
	private CheckMenuItem suppressFormalFoodMenuItem;

	@FXML
	private VBox topMainVBox;

	@FXML
	private MenuItem undoMenuItem;

	@FXML
	private CheckMenuItem useColorsMenuItem;

	@FXML
	private CheckMenuItem useDarkThemeCheckMenuItem;

	@FXML
	private CheckMenuItem useMultiCopyFoodNodesMenuItem;

	@FXML
	private Menu windowMenu;

	@FXML
	private CheckMenuItem wrapTextMenuItem;

	@FXML
	private MenuItem zoomToFitMenuItem;

	@FXML
	private MenuItem zoomInHorizontallyMenuItem;

	@FXML
	private MenuItem zoomOutHorizontallyMenuItem;

	@FXML
	private MenuItem zoomInVerticallyMenuItem;

	@FXML
	private MenuItem zoomOutVerticallyMenuItem;

	@FXML
	private Button zoomInHorizontallyButton;

	@FXML
	private Button zoomOutHorizontallyButton;

	@FXML
	private Button zoomInVerticallyButton;

	@FXML
	private Button zoomOutVerticallyButton;

	@FXML
	private CheckMenuItem showNotificationsCheckMenuItem;

	@FXML
	private AnchorPane rootPane;

	@FXML
	private AnchorPane innerAnchorPane;

	@FXML
	private Button undoFoodButton;

	@FXML
	private Button redoFoodButton;

	@FXML
	private Button undoReactionsButton;

	@FXML
	private Button redoReactionsButton;

	@FXML
	private VBox topVBox;

	@FXML
	private Button importButton;

	@FXML
	private MenuItem stratifyReactionsAndMoleculesMenuItem;

	@FXML
	private RadioMenuItem reactionPrecedenceNetworkRadioMenuItem;

	@FXML
	private RadioMenuItem reactionsStratificationNetworkRadioItem;

	@FXML
	private RadioMenuItem reactionsRequiredMoleculesStratificationNetworkMenuItem;

	@FXML
	private RadioMenuItem reactionsAllMoleculesStratificationNetworkRadioItem;

	@FXML
	private RadioMenuItem forceDirectedLayoutRadioMenuItem;

	@FXML
	private RadioMenuItem layeredLayoutRadioMenuItem;

	private ZoomableScrollPane zoomableScrollPane;

	@FXML
	void initialize() {
		{
			MaterialIcons.setIcon(fileMenuButton, MaterialIcons.file_open);
			MaterialIcons.setIcon(importButton, MaterialIcons.download);
			MaterialIcons.setIcon(runMenuButton, MaterialIcons.play_circle_filled);

			MaterialIcons.setIcon(computeNetworkMenuButton, MaterialIcons.tune);
			MaterialIcons.setIcon(animateNetworkMenuButton, MaterialIcons.play_circle);
			MaterialIcons.setIcon(stopAnimationButton, MaterialIcons.cancel);
			MaterialIcons.setIcon(zoomInHorizontallyButton, MaterialIcons.unfold_more, "-fx-rotate: 90;", true);
			MaterialIcons.setIcon(zoomOutHorizontallyButton, MaterialIcons.unfold_less, "-fx-rotate: 90;", true);
			MaterialIcons.setIcon(zoomInVerticallyButton, MaterialIcons.unfold_more);
			MaterialIcons.setIcon(zoomOutVerticallyButton, MaterialIcons.unfold_less);

			MaterialIcons.setIcon(selectNetworkMenuButton, MaterialIcons.checklist_rtl);

			MaterialIcons.setIcon(listMenuButton, MaterialIcons.list);

			MaterialIcons.setIcon(exportMenuButton, MaterialIcons.ios_share);
			MaterialIcons.setIcon(inceaseFontButton, MaterialIcons.text_increase);
			MaterialIcons.setIcon(decreaseFontButton, MaterialIcons.text_decrease);

			MaterialIcons.setIcon(settingsButton, MaterialIcons.settings);
			MaterialIcons.setIcon(showSideBarButton, MaterialIcons.view_sidebar, "-fx-rotate: 180;", true);
			MaterialIcons.setIcon(findButton, MaterialIcons.search);
			MaterialIcons.setIcon(findFoodTextToggleButton, MaterialIcons.search);
			MaterialIcons.setIcon(findReactionsTextToggleButton, MaterialIcons.search);

			MaterialIcons.setIcon(undoFoodButton, MaterialIcons.undo);
			MaterialIcons.setIcon(redoFoodButton, MaterialIcons.redo);

			MaterialIcons.setIcon(undoReactionsButton, MaterialIcons.undo);
			MaterialIcons.setIcon(redoReactionsButton, MaterialIcons.redo);

		}

		wrapTextMenuItem.selectedProperty().bindBidirectional(parsedReactionsTextArea.wrapTextProperty());
		wrapTextMenuItem.selectedProperty().bindBidirectional(logTextArea.wrapTextProperty());


		wrapTextMenuItem.selectedProperty().bindBidirectional(inputFoodTextArea.wrapTextProperty());
		wrapTextMenuItem.selectedProperty().bindBidirectional(inputTextArea.wrapTextProperty());

		increaseFontSizeMenuItem.setAccelerator(new KeyCharacterCombination("+", KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_ANY));
		decreaseFontSizeMenuItem.setAccelerator(new KeyCharacterCombination("/", KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_ANY));

		// if we are running on MacOS, put the specific menu items in the right places
		if (ProgramProperties.isMacOS()) {
			getMenuBar().setUseSystemMenuBar(true);
			fileMenu.getItems().remove(getQuitMenuItem());
			// windowMenu.getItems().remove(getAboutMenuItem());
			//editMenu.getItems().remove(getPreferencesMenuItem());
		}

		{
			networkTabContextMenu = networkTab.getContextMenu();
			networkTab.setContextMenu(null);
			networkTabContextMenu.getItems().addAll(BasicFX.copyMenu(selectMenu.getItems(), false));
		}

		// replace tabbed pane by splittable one

		final var tabs = new ArrayList<>(outputTabPane.getTabs());
		outputTabPane.getTabs().clear();

		outputSplittableTabPane = new SplittableTabPane();
		outputSplittableTabPane.getTabs().addAll(tabs);
		outputPane.getChildren().setAll(outputSplittableTabPane);
		if (!outputSplittableTabPane.getTabs().isEmpty())
			outputSplittableTabPane.getSelectionModel().select(0);

		inputSplitPane.heightProperty().addListener((v, o, n) -> {
			if (o.doubleValue() > 0.0 && n.doubleValue() > 0.0) {
				var newPos = inputSplitPane.getDividers().get(0).getPosition() / n.doubleValue() * o.doubleValue();
				inputSplitPane.getDividers().get(0).setPosition(newPos);
			}
		});

		inputSplitPane.getDividers().get(0).setPosition(0.3);

		mainSplitPane.widthProperty().addListener((c, o, n) -> {
			if (o.doubleValue() > 0 && n.doubleValue() > 0) {
				var newPos = mainSplitPane.getDividers().get(0).getPosition() / n.doubleValue() * o.doubleValue();
				mainSplitPane.setDividerPosition(0, newPos);
			}
		});


		{
			var stackPane = new StackPane();
			zoomableScrollPane = new ZoomableScrollPane(stackPane);
			networkPane.getChildren().add(zoomableScrollPane);
			networkPane = stackPane;
			if (false) networkPane.setPadding(new javafx.geometry.Insets(100));
			networkPane.getStyleClass().add("viewer-background");

			newRecentFileMenuItem.setOnAction(e -> newMenuItem.getOnAction().handle(e));
			newPolymerModelRecentFileMenuItem.setOnAction(e -> newPolymerModelMenuItem.getOnAction().handle(e));
			openRecentFileMenuItem.setOnAction(e -> openMenuItem.getOnAction().handle(e));

			recentFilesMenu.getItems().addListener((InvalidationListener) e -> {
				fileMenuButton.getItems().setAll(newRecentFileMenuItem, newPolymerModelRecentFileMenuItem, openRecentFileMenuItem, new SeparatorMenuItem());
				fileMenuButton.getItems().addAll(BasicFX.copyMenu(recentFilesMenu.getItems(), false));
			});
		}

		{
			computeNetworkMenuButton.getItems().addAll(BasicFX.copyMenu(networkMenu.getItems(), false));
			runMenuButton.getItems().addAll(BasicFX.copyMenu(algorithmMenu.getItems(), false));
			animateNetworkMenuButton.getItems().addAll(BasicFX.copyMenu(animateMenu.getItems(), false));

			selectNetworkMenuButton.getItems().addAll(BasicFX.copyMenu(selectMenu.getItems(), false));

			{
				var subMenu = selectNetworkMenuButton.getItems().stream().filter(t -> t instanceof Menu).map(t -> (Menu) t).filter(t -> t.getText() != null && selectReactionSystemMenu.getText().equals(t.getText())).findAny();
				subMenu.ifPresent(menu -> selectReactionSystemMenu.getItems().addListener((InvalidationListener) e -> menu.getItems().setAll(BasicFX.copyMenu(selectReactionSystemMenu.getItems(), false))));
			}

			zoomInHorizontallyButton.setOnAction(e -> zoomInHorizontallyMenuItem.getOnAction().handle(e));
			zoomInHorizontallyButton.disableProperty().bind(zoomInHorizontallyMenuItem.disableProperty());
			zoomOutHorizontallyButton.setOnAction(e -> zoomOutHorizontallyMenuItem.getOnAction().handle(e));
			zoomOutHorizontallyButton.disableProperty().bind(zoomOutHorizontallyMenuItem.disableProperty());
			zoomInVerticallyButton.setOnAction(e -> zoomInVerticallyMenuItem.getOnAction().handle(e));
			zoomInVerticallyButton.disableProperty().bind(zoomInVerticallyMenuItem.disableProperty());
			zoomOutVerticallyButton.setOnAction(e -> zoomOutVerticallyMenuItem.getOnAction().handle(e));
			zoomOutVerticallyButton.disableProperty().bind(zoomOutVerticallyMenuItem.disableProperty());

			inceaseFontButton.setOnAction(e -> increaseFontSizeMenuItem.getOnAction().handle(e));
			inceaseFontButton.disableProperty().bindBidirectional(increaseFontSizeMenuItem.disableProperty());
			decreaseFontButton.setOnAction(e -> decreaseFontSizeMenuItem.getOnAction().handle(e));
			decreaseFontButton.disableProperty().bindBidirectional(decreaseFontSizeMenuItem.disableProperty());

			selectReactionSystemMenu.disableProperty().bind(Bindings.isEmpty(selectReactionSystemMenu.getItems()));

			listMenuButton.getItems().addAll(BasicFX.copyMenu(listMenu.getItems(), false));
			listMenuButton.disableProperty().bind(runRAFMenuItem.disableProperty());

			runMenuButton.disableProperty().bind(runRAFMenuItem.disableProperty());
		}

		logTextArea.textProperty().addListener(e -> {
			RunAfterAWhile.applyInFXThread(logTextArea, () -> logTextArea.positionCaret(logTextArea.getText().length()));
		});
		parsedReactionsTextArea.textProperty().addListener(e -> {
			RunAfterAWhile.applyInFXThread(parsedReactionsTextArea, () -> parsedReactionsTextArea.positionCaret(parsedReactionsTextArea.getText().length()));
		});

		showNotificationsCheckMenuItem.selectedProperty().bindBidirectional(showNotifications);
	}

	private SplittableTabPane outputSplittableTabPane;

	// whether to show notifications. This is one setting for all windows and it is kept between sessions. Notifications
	// are off, unless the user has switched them on. Errors and warnings are written to the Log tab in either case
	private static final BooleanProperty showNotifications = new SimpleBooleanProperty(ProgramProperties.get("ShowNotifications", false));

	static {
		NotificationManager.setShowNotifications(showNotifications.get());
		showNotifications.addListener((v, o, n) -> NotificationManager.setShowNotifications(n));
	}

	private ContextMenu networkTabContextMenu;

	public MenuBar getMenuBar() {
		return menuBar;
	}

	public Menu getFileMenu() {
		return fileMenu;
	}

	public MenuButton getFileMenuButton() {
		return fileMenuButton;
	}

	public MenuItem getNewMenuItem() {
		return newMenuItem;
	}

	public MenuItem getNewPolymerModelMenuItem() {
		return newPolymerModelMenuItem;
	}

	public MenuItem getOpenMenuItem() {
		return openMenuItem;
	}

	public Menu getOpenExampleMenu() {
		return openExampleMenu;
	}

	public MenuItem getImportMenuItem() {
		return importMenuItem;
	}

	public Menu getExportMenu() {
		return exportMenu;
	}

	public MenuItem getExportSelectedNodesMenuItem() {
		return exportSelectedNodesMenuItem;
	}

	public MenuItem getExportListOfReactionsMenuItem() {
		return exportListOfReactionsMenuItem;
	}

	public MenuItem getExportNetworkGMLMenuItem() {
		return exportNetworkGMLMenuItem;
	}

	public Menu getRecentFilesMenu() {
		return recentFilesMenu;
	}

	public MenuItem getSaveMenuItem() {
		return saveMenuItem;
	}

	public MenuItem getPageSetupMenuItem() {
		return pageSetupMenuItem;
	}

	public MenuItem getPrintMenuItem() {
		return printMenuItem;
	}

	public MenuItem getCloseMenuItem() {
		return closeMenuItem;
	}

	public MenuItem getQuitMenuItem() {
		return quitMenuItem;
	}

	public Menu getEditMenu() {
		return editMenu;
	}

	public MenuItem getUndoMenuItem() {
		return undoMenuItem;
	}

	public MenuItem getRedoMenuItem() {
		return redoMenuItem;
	}

	public MenuItem getCutMenuItem() {
		return cutMenuItem;
	}

	public MenuItem getCopyMenuItem() {
		return copyMenuItem;
	}

	public MenuItem getPasteMenuItem() {
		return pasteMenuItem;
	}

	public MenuItem getClearMenuItem() {
		return clearMenuItem;
	}

	public MenuItem getFindMenuItem() {
		return findMenuItem;
	}

	public MenuItem getFindAgainMenuItem() {
		return findAgainMenuItem;
	}

	public MenuItem getSelectAllMenuItem() {
		return selectAllMenuItem;
	}

	public MenuItem getSelectNoneMenuItem() {
		return selectNoneMenuItem;
	}

	public MenuItem getSelectInvertedMenuItem() {
		return selectInvertedMenuItem;
	}

	public MenuItem getSelectNodesMenuItem() {
		return selectNodesMenuItem;
	}

	public MenuItem getSelectEdgesMenuItem() {
		return selectEdgesMenuItem;
	}

	public Menu getSelectReactionSystemMenu() {
		return selectReactionSystemMenu;
	}

	public MenuItem getSelectFoodMenuItem() {
		return selectFoodMenuItem;
	}

	public MenuItem getSelectMoleculesMenuItem() {
		return selectMoleculesMenuItem;
	}

	public MenuItem getSelectReactionsMenuItem() {
		return selectReactionsMenuItem;
	}

	public MenuItem getSelectConnectedComponentMenuItem() {
		return selectConnectedComponentMenuItem;
	}

	public MenuItem getSelectForwardNodesMenuItem() {
		return selectForwardNodesMenuItem;
	}

	public MenuItem getSelectFromPreviousWindowMenuItem() {
		return selectFromPreviousWindowMenuItem;
	}

	public Menu getAlgorithmMenu() {
		return algorithmMenu;
	}

	public MenuItem getComputeNetworkMenuItem() {
		return computeNetworkMenuItem;
	}

	public MenuItem getRunCAFMenuItem() {
		return runCAFMenuItem;
	}

	public MenuItem getRunRAFMenuItem() {
		return runRAFMenuItem;
	}

	public MenuItem getRunStrictlyAutocatalyticRAFMenuItem() {
		return runStrictlyAutocatalyticRAFMenuItem;
	}

	public MenuItem getRunMinRAFGeneratingElementMenuItem() {
		return runMinRAFGeneratingElementMenuItem;
	}

	public MenuItem getRunPseudoRAFMenuItem() {
		return runPseudoRAFMenuItem;
	}

	public MenuItem getRunMuCAFMenuItem() {
		return runMuCAFMenuItem;
	}

	public MenuItem getRunURAFMenuItem() {
		return runURAFMenuItem;
	}

	public MenuItem getRunMaxURAFsMenuItem() {
		return runMaxURAFsMenuItem;
	}

	public MenuItem getRunMinIRAFMenuItem() {
		return runMinIRAFMenuItem;
	}

	public MenuItem getRunTrivialCAFsAlgorithmMenuItem() {
		return runTrivialCAFsAlgorithmMenuItem;
	}

	public MenuItem getRunTrivialRAFsAlgorithmMenuItem() {
		return runTrivialRAFsAlgorithmMenuItem;
	}

	public MenuItem getRunQuotientRAFMenuItem() {
		return runQuotientRAFMenuItem;
	}

	public MenuItem getRunCoreRAFMenuItem() {
		return runCoreRAFMenuItem;
	}

	public MenuItem getRemoveTrivialRAFsAlgorithmMenuItem() {
		return removeTrivialRAFsAlgorithmMenuItem;
	}

	public MenuItem getRunMuCAFMultipleTimesMenuItem() {
		return runMuCAFMultipleTimesMenuItem;
	}

	public MenuItem getSpontaneousInRafMenuItem() {
		return spontaneousInRafMenuItem;
	}

	public MenuItem getGreedyGrowMenuItem() {
		return greedyGrowMenuItem;
	}

	public MenuItem getReactionDependenciesMenuItem() {
		return reactionDependenciesMenuItem;
	}

	public MenuItem getMoleculeDependenciesMenuItem() {
		return moleculeDependenciesMenuItem;
	}

	public CheckMenuItem getComputeImportanceCheckMenuItem() {
		return computeImportanceCheckMenuItem;
	}

	public MenuItem getGraphEmbedderIterationsMenuItem() {
		return graphEmbedderIterationsMenuItem;
	}

	public CheckMenuItem getAnimateCAFCheckMenuItem() {
		return animateCAFCheckMenuItem;
	}

	public CheckMenuItem getAnimateRAFCheckMenuItem() {
		return animateRAFCheckMenuItem;
	}

	public CheckMenuItem getAnimateMaxRAFCheckMenuItem() {
		return animateMaxRAFCheckMenuItem;
	}

	public CheckMenuItem getAnimateInhibitionsMenuItem() {
		return animateInhibitionsMenuItem;
	}

	public MenuItem getStopAnimationMenuItem() {
		return stopAnimationMenuItem;
	}

	public MenuItem getIncreaseFontSizeMenuItem() {
		return increaseFontSizeMenuItem;
	}

	public MenuItem getDecreaseFontSizeMenuItem() {
		return decreaseFontSizeMenuItem;
	}

	public MenuItem getZoomToFitMenuItem() {
		return zoomToFitMenuItem;
	}

	public MenuItem getZoomInHorizontallyMenuItem() {
		return zoomInHorizontallyMenuItem;
	}

	public MenuItem getZoomOutHorizontallyMenuItem() {
		return zoomOutHorizontallyMenuItem;
	}

	public MenuItem getZoomInVerticallyMenuItem() {
		return zoomInVerticallyMenuItem;
	}

	public MenuItem getZoomOutVerticallyMenuItem() {
		return zoomOutVerticallyMenuItem;
	}

	public CheckMenuItem getWrapTextMenuItem() {
		return wrapTextMenuItem;
	}

	public MenuItem getFullScreenMenuItem() {
		return fullScreenMenuItem;
	}

	public MenuItem getShowNodeLabels() {
		return showNodeLabels;
	}

	public RadioMenuItem getFullGraphRadioMenuItem() {
		return fullGraphRadioMenuItem;
	}

	public RadioMenuItem getReactionDependencyGraphRadioMenuItem() {
		return reactionDependencyGraphRadioMenuItem;
	}

	public RadioMenuItem getMoleculeDependencyGraphRadioMenuItem() {
		return moleculeDependencyGraphRadioMenuItem;
	}

	public RadioMenuItem getAssociationGraphRadioMenuItem() {
		return associationGraphRadioMenuItem;
	}

	public RadioMenuItem getReactantAssociationRadioMenuItem() {
		return reactantAssociationRadioMenuItem;
	}


	public RadioMenuItem getReactionPrecedenceNetworkRadioMenuItem() {
		return reactionPrecedenceNetworkRadioMenuItem;
	}

	public RadioMenuItem getReactionsStratificationNetworkRadioItem() {
		return reactionsStratificationNetworkRadioItem;
	}

	public RadioMenuItem getReactionsRequiredMoleculesStratificationNetworkMenuItem() {
		return reactionsRequiredMoleculesStratificationNetworkMenuItem;
	}

	public RadioMenuItem getReactionsAllMoleculesStratificationNetworkRadioItem() {
		return reactionsAllMoleculesStratificationNetworkRadioItem;
	}

	public RadioMenuItem getForceDirectedLayoutRadioMenuItem() {
		return forceDirectedLayoutRadioMenuItem;
	}

	public RadioMenuItem getLayeredLayoutRadioMenuItem() {
		return layeredLayoutRadioMenuItem;
	}

	public CheckMenuItem getSuppressCatalystEdgesMenuItem() {
		return suppressCatalystEdgesMenuItem;
	}

	public CheckMenuItem getSuppressFormalFoodMenuItem() {
		return suppressFormalFoodMenuItem;
	}

	public CheckMenuItem getUseMultiCopyFoodNodesMenuItem() {
		return useMultiCopyFoodNodesMenuItem;
	}

	public Menu getWindowMenu() {
		return windowMenu;
	}

	public MenuItem getAboutMenuItem() {
		return aboutMenuItem;
	}

	public MenuItem getCheckForUpdatesMenuItem() {
		return checkForUpdatesMenuItem;
	}

	public ToolBar getMainToolBar() {
		return mainToolBar;
	}

	public Button getStopAnimationButton() {
		return stopAnimationButton;
	}

	public FlowPane getBottomFlowPane() {
		return bottomFlowPane;
	}

	public Label getMemoryUsageLabel() {
		return memoryUsageLabel;
	}

	public SplitPane getMainSplitPane() {
		return mainSplitPane;
	}

	public VBox getFoodInputVBox() {
		return foodInputVBox;
	}

	public TextArea getInputFoodTextArea() {
		return inputFoodTextArea;
	}

	public VBox getReactionsInputVBox() {
		return reactionsInputVBox;
	}

	public TextArea getInputTextArea() {
		return inputTextArea;
	}

	public Tab getParsedReactionsTab() {
		return parsedReactionsTab;
	}

	public TextArea getParsedReactionsTextArea() {
		return parsedReactionsTextArea;
	}

	public Tab getNetworkTab() {
		return networkTab;
	}

	public Label getGraphTypeLabel() {
		return graphTypeLabel;
	}

	public BorderPane getNetworkBorderPane() {
		return networkBorderPane;
	}

	public VBox getNetworkVBox() {
		return networkVBox;
	}

	public ContextMenu getNetworkContextMenu() {
		return networkContextMenu;
	}

	public MenuItem getcopyNetworkContextMenuItem() {
		return copyNetworkContextMenuItem;
	}

	public Tab getLogTab() {
		return logTab;
	}

	public TextArea getLogTextArea() {
		return logTextArea;
	}

	public SplittableTabPane getOutputTabPane() {
		return outputSplittableTabPane;
	}

	public ContextMenu getNetworkTabContextMenu() {
		return networkTabContextMenu;
	}

	public Label getInputFoodSizeLabel() {
		return inputFoodSizeLabel;
	}

	public Label getInputReactionsSizeLabel() {
		return inputReactionsSizeLabel;
	}

	public ZoomableScrollPane getNetworkScrollPane() {
		return zoomableScrollPane;
	}

	public CheckMenuItem getMoveLabelsMenuItem() {
		return moveLabelsMenuItem;
	}

	public CheckMenuItem getUseColorsMenuItem() {
		return useColorsMenuItem;
	}

	public CheckMenuItem getUseDarkThemeCheckMenuItem() {
		return useDarkThemeCheckMenuItem;
	}

	public MenuItem getClearLogMenuItem() {
		return clearLogMenuItem;
	}

	public MenuItem getListCatalystsMenuItem() {
		return listCatalystsMenuItem;
	}

	public MenuItem getListInhibitorsMenuItem() {
		return listInhibitorsMenuItem;
	}

	public MenuItem getListProductsMenuItem() {
		return listProductsMenuItem;
	}

	public MenuItem getListReactantsMenuItem() {
		return listReactantsMenuItem;
	}

	public MenuItem getListReactionsMenuItem() {
		return listReactionsMenuItem;
	}

	public MenuItem getListFoodMenuItem() {
		return listFoodMenuItem;
	}

	public StackPane getNetworkPane() {
		return networkPane;
	}

	public AnchorPane getNetworkCopyPane() {
		return networkCopyPane;
	}

	public MenuButton getAnimateNetworkMenuButton() {
		return animateNetworkMenuButton;
	}

	public VBox getTopMainVBox() {
		return topMainVBox;
	}

	public ToggleButton getFindButton() {
		return findButton;
	}

	public MenuButton getExportMenuButton() {
		return exportMenuButton;
	}

	public MenuItem getCopyExportMenuItem() {
		return copyExportMenuItem;
	}

	public MenuItem getExportExportMenuItem() {
		return exportExportMenuItem;
	}

	public MenuItem getCopyNetworkContextMenuItem() {
		return copyNetworkContextMenuItem;
	}

	public ToggleButton getFindFoodTextToggleButton() {
		return findFoodTextToggleButton;
	}

	public ToggleButton getFindReactionsTextToggleButton() {
		return findReactionsTextToggleButton;
	}

	public AnchorPane getInnerAnchorPane() {
		return innerAnchorPane;
	}

	public ToggleButton getSettingsButton() {
		return settingsButton;
	}

	public ToggleButton getShowSideBarButton() {
		return showSideBarButton;
	}

	public Button getUndoFoodButton() {
		return undoFoodButton;
	}

	public Button getRedoFoodButton() {
		return redoFoodButton;
	}

	public Button getUndoReactionsButton() {
		return undoReactionsButton;
	}

	public Button getRedoReactionsButton() {
		return redoReactionsButton;
	}

	public AnchorPane getRootPane() {
		return rootPane;
	}

	public VBox getTopVBox() {
		return topVBox;
	}

	public Button getImportButton() {
		return importButton;
	}

	public MenuItem getStratifyReactionsAndMoleculesMenuItem() {
		return stratifyReactionsAndMoleculesMenuItem;
	}

	public MenuItem getShowUserManualMenuItem() {
		return showUserManualMenuItem;
	}
}