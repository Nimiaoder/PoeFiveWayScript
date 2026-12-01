package liu.poe.fiveway.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import liu.poe.fiveway.i18n.I18n;

import java.util.function.Consumer;
import java.util.function.Function;

/** 通用對話框 (訊息 / 確認 / 文字輸入 / 進度) */
public class DialogController {

    @FXML private StackPane backdrop;
    @FXML private Label titleLabel;
    @FXML private Label messageLabel;
    @FXML private TextField inputField;
    @FXML private Label errorLabel;
    @FXML private ProgressBar progressBar;
    @FXML private HBox actions;
    @FXML private Button cancelBtn;
    @FXML private Button confirmBtn;

    private Runnable onConfirm;
    private boolean progressMode;
    /** 強制提示：點背景不會關閉 */
    private boolean locked;
    /** 文字輸入模式 (prompt)：確定時先驗證輸入內容 */
    private boolean inputMode;
    private Function<String, String> inputValidator;
    private Consumer<String> onInput;

    @FXML
    private void initialize() {
        // 重新輸入時清掉上一次的錯誤訊息
        inputField.textProperty().addListener((o, ov, nv) -> UiUtil.show(errorLabel, false));
    }

    public void show(String title, String message, String confirmText, String cancelText, Runnable onConfirm) {
        this.onConfirm = onConfirm;
        this.progressMode = false;
        this.locked = false;
        resetInput();
        titleLabel.setText(title);
        messageLabel.setText(message);
        UiUtil.show(progressBar, false);
        UiUtil.show(actions, true);
        confirmBtn.setText(confirmText != null ? confirmText : I18n.t("common.ok"));
        UiUtil.show(cancelBtn, cancelText != null);
        if (cancelText != null) cancelBtn.setText(cancelText);
        UiUtil.show(backdrop, true);
    }

    /** 只有一個按鈕、不能點背景關閉的提示 (只能按按鈕，按下後執行 onConfirm) */
    public void showNotice(String title, String message, String confirmText, Runnable onConfirm) {
        show(title, message, confirmText, null, onConfirm);
        this.locked = true;
    }

    /** 文字輸入對話框：驗證通過 (validator 回傳 null) 後才關閉並呼叫 onOk；失敗則在對話框內顯示錯誤 */
    public void prompt(String title, String message, String initial, Function<String, String> validator, Consumer<String> onOk) {
        show(title, message, null, I18n.t("common.cancel"), null);
        inputMode = true;
        inputValidator = validator;
        onInput = onOk;
        inputField.setText(initial == null ? "" : initial);
        UiUtil.show(inputField, true);
        Platform.runLater(() -> {
            inputField.requestFocus();
            inputField.selectAll();
        });
    }

    private void resetInput() {
        inputMode = false;
        inputValidator = null;
        onInput = null;
        UiUtil.show(inputField, false);
        UiUtil.show(errorLabel, false);
    }

    public void showProgress(String title, String message) {
        this.onConfirm = null;
        this.locked = false;
        resetInput();
        this.progressMode = true;
        titleLabel.setText(title);
        messageLabel.setText(message);
        progressBar.setProgress(ProgressIndicator.INDETERMINATE_PROGRESS);
        UiUtil.show(progressBar, true);
        UiUtil.show(actions, false);
        UiUtil.show(backdrop, true);
    }

    public void setProgress(double value) {
        progressBar.setProgress(value < 0 ? ProgressIndicator.INDETERMINATE_PROGRESS : value);
    }

    public void close() {
        UiUtil.show(backdrop, false);
        resetInput();
        progressMode = false;
        locked = false;
    }

    @FXML
    private void onBackdropClick() {
        if (!progressMode && !locked) close();
    }

    @FXML
    private void consume(MouseEvent e) {
        e.consume();
    }

    @FXML
    private void onCancel() {
        close();
    }

    /** 先關閉再執行回呼，讓回呼可以再開啟新的對話框 */
    @FXML
    private void onConfirm() {
        if (inputMode) {
            String text = inputField.getText() == null ? "" : inputField.getText().trim();
            String err = inputValidator == null ? null : inputValidator.apply(text);
            if (err != null) {
                errorLabel.setText(err);
                UiUtil.show(errorLabel, true);
                return;
            }
            Consumer<String> in = onInput;
            close();
            if (in != null) in.accept(text);
            return;
        }
        Runnable cb = onConfirm;
        close();
        if (cb != null) cb.run();
    }
}
