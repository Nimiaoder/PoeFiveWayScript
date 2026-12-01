package liu.poe.fiveway.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import liu.poe.fiveway.app.AppContext;

import java.util.function.Consumer;
import java.util.function.Function;

/** 主畫面：標題列 + 分頁 (主頁 / 設定) + 對話框覆蓋層 */
public class MainController implements UiHost {

    @FXML private ToggleGroup tabGroup;
    @FXML private ToggleButton homeTab;
    @FXML private ToggleButton settingsTab;
    @FXML private ScrollPane homeScroll;
    @FXML private ScrollPane settingsScroll;

    // fx:include 的子控制器 (名稱 = fx:id + "Controller")
    @FXML private TitleBarController titleBarController;
    @FXML private ScriptControlController scriptControlController;
    @FXML private KeyConfigController keyConfigController;
    @FXML private BuffPanelController buffPanelController;
    @FXML private SettingsPanelController settingsPanelController;
    @FXML private BuffEditorController buffEditorController;
    @FXML private DialogController dialogController;

    @FXML
    private void initialize() {
        // 分頁不可被取消選取
        tabGroup.selectedToggleProperty().addListener((o, old, now) -> {
            if (now == null && old != null) {
                old.setSelected(true);
            } else {
                showTab();
            }
        });
    }

    /** 由 PoeFiveWayApp 在 FXML 載入完成後呼叫 */
    public void init(int tabIndex) {
        AppContext.get().setUi(this);
        titleBarController.init();
        scriptControlController.init();
        keyConfigController.init();
        buffPanelController.init();
        settingsPanelController.init();
        (tabIndex == 1 ? settingsTab : homeTab).setSelected(true);
        showTab();
    }

    public int selectedTab() {
        Toggle t = tabGroup.getSelectedToggle();
        return t == settingsTab ? 1 : 0;
    }

    private void showTab() {
        boolean home = selectedTab() == 0;
        UiUtil.show(homeScroll, home);
        UiUtil.show(settingsScroll, !home);

        // 分頁按鈕不可取得焦點，切換時原本的焦點節點被隱藏，JavaFX 會把焦點移到
        // 另一頁的可聚焦控制項，ScrollPane 又會自動捲動讓焦點可見，造成跳到最底。
        // 改把焦點交給 ScrollPane 本身，並在版面配置完成後捲回最頂端。
        ScrollPane target = home ? homeScroll : settingsScroll;
        target.requestFocus();
        target.setVvalue(0);
        // 程式剛啟動時 Scene 尚未顯示，上面的 requestFocus 無效，JavaFX 會自動把焦點
        // 給第一個可聚焦的輸入框 (按下後等待 ? 毫秒)。延後到顯示後再取走焦點。
        Platform.runLater(() -> {
            target.requestFocus();
            target.setVvalue(0);
        });
    }

    // ── UiHost ─────────────────────────────────────────────────────────
    @Override
    public void showError(String message) {
        dialogController.show(liu.poe.fiveway.i18n.I18n.t("dialog.title.cannotSet"), message, null, null, null);
    }

    @Override
    public void showMessage(String title, String message) {
        dialogController.show(title, message, null, null, null);
    }

    @Override
    public void showDialog(String title, String message, String confirmText, String cancelText, Runnable onConfirm) {
        dialogController.show(title, message, confirmText, cancelText, onConfirm);
    }

    @Override
    public void showNotice(String title, String message, String confirmText, Runnable onConfirm) {
        dialogController.showNotice(title, message, confirmText, onConfirm);
    }

    @Override
    public void confirm(String title, String message, Runnable onOk) {
        dialogController.show(title, message, null, liu.poe.fiveway.i18n.I18n.t("common.cancel"), onOk);
    }

    @Override
    public void prompt(String title, String message, String initial, Function<String, String> validator, Consumer<String> onOk) {
        dialogController.prompt(title, message, initial, validator, onOk);
    }

    @Override
    public void showProgress(String title, String message) {
        dialogController.showProgress(title, message);
    }

    @Override
    public void setProgress(double value) {
        dialogController.setProgress(value);
    }

    @Override
    public void closeProgress() {
        dialogController.close();
    }

    @Override
    public void openBuffEditor(String buffId) {
        buffEditorController.open(buffId);
    }
}
