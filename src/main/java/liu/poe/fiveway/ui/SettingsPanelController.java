package liu.poe.fiveway.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.css.PseudoClass;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import liu.poe.fiveway.app.AppContext;
import liu.poe.fiveway.config.AppConfig;
import liu.poe.fiveway.i18n.I18n;
import liu.poe.fiveway.model.KeyCombo;
import liu.poe.fiveway.model.Settings;
import liu.poe.fiveway.store.ProfileStore;
import liu.poe.fiveway.ui.component.KeyRecorder;
import liu.poe.fiveway.ui.component.ToggleSwitch;

import java.util.List;

/** 設定頁：設定檔管理、透明度、置頂、語言、隱藏畫面快捷鍵、Attack Resume Delay、重設、檢查更新 */
public class SettingsPanelController {

    private static final double OP_MIN = 0.3;
    private static final double OP_MAX = 1.0;
    private static final PseudoClass DROP_TARGET = PseudoClass.getPseudoClass("drop-target");

    @FXML private Label profileLabel;
    @FXML private ComboBox<String> profileCombo;
    @FXML private Button addProfileBtn;
    @FXML private Button renameProfileBtn;
    @FXML private Button deleteProfileBtn;
    @FXML private Button orderToggleBtn;
    @FXML private VBox orderBox;
    @FXML private ListView<String> orderList;
    @FXML private Button moveUpBtn;
    @FXML private Button moveDownBtn;
    @FXML private Slider opacitySlider;
    @FXML private Label opacityLabel;
    @FXML private ToggleSwitch alwaysOnTopSwitch;
    @FXML private ComboBox<I18n.Language> languageCombo;
    @FXML private ToggleSwitch hideSwitch;
    @FXML private HBox hideRow;
    @FXML private KeyRecorder hideRecorder;
    @FXML private TextField resumeDelayField;
    @FXML private Button resetBtn;
    @FXML private Button checkBtn;

    private AppContext ctx;
    private boolean updating = false;
    private boolean checking = false;
    /** 排序清單中目前選取 (要移動) 的設定檔名稱 */
    private String orderSelected;

    public void init() {
        ctx = AppContext.get();

        profileCombo.setOnAction(e -> onProfileSelect());
        initOrderList();

        languageCombo.getItems().setAll(I18n.Language.values());
        languageCombo.setOnAction(e -> onLanguage());

        opacitySlider.valueProperty().addListener((o, ov, nv) -> {
            updateSliderTrack();
            if (updating) return;
            double v = nv.doubleValue();
            ctx.update(s -> s.opacity = v);
            ctx.window().setOpacity(v);
        });
        // 滑桿軌道要等 skin 建立後才能套用「已填滿」樣式
        opacitySlider.skinProperty().addListener((o, ov, nv) -> Platform.runLater(this::updateSliderTrack));

        hideRecorder.setOnChange(this::setHideHotkey);
        UiUtil.bindInt(resumeDelayField, () -> ctx.settings().attackResumeDelay,
                v -> ctx.update(s -> s.attackResumeDelay = v), false, 0);

        ctx.addListener(this::refresh);
        refresh();
    }

    private void refresh() {
        Settings s = ctx.settings();
        boolean running = ctx.isRunning();
        updating = true;
        try {
            List<String> names = ctx.profiles().names();
            if (!names.equals(profileCombo.getItems())) profileCombo.getItems().setAll(names);
            profileCombo.setValue(ctx.profiles().active());
            profileLabel.setText(I18n.t("row.profile", names.size(), AppConfig.MAX_PROFILES));
            if (!names.equals(orderList.getItems())) orderList.getItems().setAll(names);
            if (orderSelected == null || !names.contains(orderSelected)) orderSelected = ctx.profiles().active();
            orderList.getSelectionModel().select(orderSelected);
            orderList.refresh();   // 更新「●」使用中標記
            orderToggleBtn.setText(I18n.t(orderBox.isVisible() ? "btn.profile.sortClose" : "btn.profile.sortOpen"));
            opacitySlider.setMin(OP_MIN);
            opacitySlider.setMax(OP_MAX);
            opacitySlider.setValue(s.opacity);
            opacityLabel.setText(Math.round(s.opacity * 100) + "%");
            alwaysOnTopSwitch.setSelected(s.alwaysOnTop);
            languageCombo.setValue(I18n.current());
            hideSwitch.setSelected(s.hideEnabled);
            UiUtil.show(hideRow, s.hideEnabled);
            hideRecorder.setValue(s.hideHotkey);
            UiUtil.syncInt(resumeDelayField, s.attackResumeDelay, 0);
        } finally {
            updating = false;
        }
        updateSliderTrack();
        // 腳本啟動期間，除「透明度」「永遠置頂」「隱藏畫面」「語言」外，其餘控制停用
        int profileCount = ctx.profiles().count();
        profileCombo.setDisable(running);
        addProfileBtn.setDisable(running || profileCount >= AppConfig.MAX_PROFILES);
        renameProfileBtn.setDisable(running);
        deleteProfileBtn.setDisable(running || profileCount <= 1);
        orderList.setDisable(running);
        updateOrderButtons();
        resumeDelayField.setDisable(running);
        resetBtn.setDisable(running);
        checkBtn.setDisable(checking);
        checkBtn.setText(I18n.t(checking ? "btn.checking" : "btn.check"));
    }

    /** 軌道左側以強調色填滿到目前數值 */
    private void updateSliderTrack() {
        Node track = opacitySlider.lookup(".track");
        if (track == null) return;
        double pct = (opacitySlider.getValue() - OP_MIN) / (OP_MAX - OP_MIN) * 100;
        track.setStyle("-fx-background-color: linear-gradient(to right, -accent 0%, -accent "
                + pct + "%, -slider-track " + pct + "%, -slider-track 100%);");
    }

    private void setHideHotkey(KeyCombo v) {
        if (v != null) {
            String dup = ctx.duplicateOf(v, "hide");
            if (dup != null) {
                ctx.ui().showError(I18n.t("dup.message", dup));
                return;
            }
        }
        ctx.update(s -> s.hideHotkey = v);
    }

    // ── 設定檔 ─────────────────────────────────────────────────────────
    private void onProfileSelect() {
        if (updating) return;
        String name = profileCombo.getValue();
        if (name == null || name.equals(ctx.profiles().active())) return;
        ctx.applyProfile(name);
    }

    /** 排序清單：點選 = 選取要移動的項目；拖曳 = 直接調整順序 (拖到哪一項就放到那一項的位置) */
    private void initOrderList() {
        orderList.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            if (updating || nv == null) return;
            orderSelected = nv;
            updateOrderButtons();
        });
        orderList.setCellFactory(lv -> {
            ListCell<String> cell = new ListCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    boolean isActive = !empty && item != null && item.equals(ctx.profiles().active());
                    setText(empty || item == null ? null : (isActive ? "● " + item : item));
                }
            };
            cell.setOnDragDetected(e -> {
                if (cell.getItem() == null || ctx.isRunning()) return;
                Dragboard db = cell.startDragAndDrop(TransferMode.MOVE);
                ClipboardContent content = new ClipboardContent();
                content.putString(cell.getItem());
                db.setContent(content);
                e.consume();
            });
            cell.setOnDragOver(e -> {
                if (e.getGestureSource() != cell && e.getDragboard().hasString()) {
                    e.acceptTransferModes(TransferMode.MOVE);
                }
                e.consume();
            });
            cell.setOnDragEntered(e -> {
                if (e.getGestureSource() != cell && e.getDragboard().hasString()) {
                    cell.pseudoClassStateChanged(DROP_TARGET, true);
                }
            });
            cell.setOnDragExited(e -> cell.pseudoClassStateChanged(DROP_TARGET, false));
            cell.setOnDragDropped((DragEvent e) -> {
                Dragboard db = e.getDragboard();
                boolean ok = false;
                if (db.hasString()) {
                    // 放在空白處 (index 超出清單) 視為移到最後
                    int to = Math.min(cell.getIndex(), orderList.getItems().size() - 1);
                    orderSelected = db.getString();
                    ctx.moveProfile(db.getString(), to);
                    ok = true;
                }
                cell.pseudoClassStateChanged(DROP_TARGET, false);
                e.setDropCompleted(ok);
                e.consume();
            });
            cell.setOnDragDone(DragEvent::consume);
            return cell;
        });
    }

    private void updateOrderButtons() {
        List<String> names = ctx.profiles().names();
        int idx = names.indexOf(orderSelected);
        boolean canOrder = !ctx.isRunning() && names.size() > 1 && idx >= 0;
        moveUpBtn.setDisable(!canOrder || idx <= 0);
        moveDownBtn.setDisable(!canOrder || idx >= names.size() - 1);
    }

    @FXML
    private void onToggleOrder() {
        UiUtil.show(orderBox, !orderBox.isVisible());
        orderToggleBtn.setText(I18n.t(orderBox.isVisible() ? "btn.profile.sortClose" : "btn.profile.sortOpen"));
    }

    @FXML
    private void onMoveUp() {
        int idx = ctx.profiles().names().indexOf(orderSelected);
        if (idx > 0) ctx.moveProfile(orderSelected, idx - 1);
    }

    @FXML
    private void onMoveDown() {
        int idx = ctx.profiles().names().indexOf(orderSelected);
        if (idx >= 0) ctx.moveProfile(orderSelected, idx + 1);
    }

    @FXML
    private void onAddProfile() {
        ctx.addProfile();
    }

    @FXML
    private void onRenameProfile() {
        String old = ctx.profiles().active();
        if (old == null) return;
        ctx.ui().prompt(I18n.t("profile.rename.title"), I18n.t("profile.rename.message"), old,
                name -> profileNameError(name, old), name -> ctx.renameProfile(old, name));
    }

    @FXML
    private void onDeleteProfile() {
        String name = ctx.profiles().active();
        if (name == null) return;
        ctx.ui().confirm(I18n.t("profile.delete.title"), I18n.t("profile.delete.message", name),
                () -> ctx.deleteProfile(name));
    }

    /** 名稱驗證 → 錯誤訊息；通過回傳 null */
    private String profileNameError(String name, String except) {
        String key = ctx.profiles().validateName(name, except);
        if (key == null) return null;
        return ProfileStore.ERR_TOO_LONG.equals(key) ? I18n.t(key, AppConfig.PROFILE_NAME_MAX) : I18n.t(key);
    }

    @FXML
    private void onAlwaysOnTop() {
        boolean v = alwaysOnTopSwitch.isSelected();
        ctx.update(s -> s.alwaysOnTop = v);
        ctx.window().setAlwaysOnTop(v);
    }

    @FXML
    private void onHideSwitch() {
        boolean v = hideSwitch.isSelected();
        ctx.update(s -> s.hideEnabled = v);
    }

    private void onLanguage() {
        if (updating) return;
        I18n.Language lang = languageCombo.getValue();
        if (lang == null || lang == I18n.current()) return;
        ctx.update(s -> s.language = lang.code);
        I18n.setLanguage(lang);
        // 所有文字都要重新載入：重建整個 UI (設定都存在檔案/記憶體，不會遺失)
        Platform.runLater(() -> ctx.host().rebuildUi());
    }

    @FXML
    private void onReset() {
        ctx.ui().confirm(I18n.t("reset.title"), I18n.t("reset.message"), ctx::resetSettings);
    }

    @FXML
    private void onCheckUpdate() {
        if (checking) return;
        checking = true;
        refresh();
        ctx.updateFlow().check(true, () -> {
            checking = false;
            refresh();
        });
    }
}
