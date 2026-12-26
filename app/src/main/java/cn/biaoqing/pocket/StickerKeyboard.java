package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.inputmethodservice.InputMethodService;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.lang.ref.WeakReference;

public final class StickerKeyboard extends InputMethodService {
  private static WeakReference<StickerKeyboard> current = new WeakReference<>(null);
  private FrameLayout frame;
  private Ui ui;
  private int generation;
  private boolean active;

  // Never read surrounding text, contacts or the conversation. Only hand off an explicitly selected
  // image.
  static StickerKeyboard active() {
    StickerKeyboard k = current.get();
    return k != null && k.chatReady() ? k : null;
  }

  int session() {
    return generation;
  }

  private boolean chatReady() {
    EditorInfo e = getCurrentInputEditorInfo();
    return active
        && e != null
        && Delivery.chat(e.packageName)
        && getCurrentInputConnection() != null;
  }

  boolean inQQ() {
    return chatReady() && Delivery.QQ.equals(getCurrentInputEditorInfo().packageName);
  }

  enum Outcome {
    INSERTED,
    SHOW_OPTIONS,
    COPY,
    STALE
  }

  static Outcome handoff(EditorInfo editor, InputConnection connection, Sticker s) {
    if (editor == null || connection == null || !Delivery.chat(editor.packageName))
      return Outcome.STALE;
    if (Delivery.attach(editor, connection, s)) return Outcome.INSERTED;
    return Delivery.QQ.equals(editor.packageName) ? Outcome.SHOW_OPTIONS : Outcome.COPY;
  }

  Outcome insert(Sticker s, int expected) {
    if (expected != generation || !chatReady()) return Outcome.STALE;
    Outcome result = handoff(getCurrentInputEditorInfo(), getCurrentInputConnection(), s);
    if (result == Outcome.INSERTED) requestHideSelf(0);
    return result;
  }

  private void pick(Sticker s, int session) {
    switch (insert(s, session)) {
      case SHOW_OPTIONS:
        preview(s, true);
        break;
      case COPY:
        if (Delivery.copy(ui, s)) requestHideSelf(0);
        break;
      case STALE:
        ui.toast("输入框已切换，请重新选图");
        break;
      case INSERTED:
        break;
    }
  }

  @Override
  public View onCreateInputView() {
    ui = new Ui(this);
    frame = new FrameLayout(this);
    frame.setBackgroundColor(WHITE);
    return frame;
  }

  @Override
  public boolean onEvaluateFullscreenMode() {
    return false;
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting) {
    super.onStartInput(info, restarting);
    generation++;
    current = new WeakReference<>(this);
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting) {
    super.onStartInputView(info, restarting);
    active = true;
    current = new WeakReference<>(this);
    Sticker pending = chatReady() ? Pocket.get(this).takeOffer() : null;
    if (pending != null) confirm(pending);
    else showGrid();
  }

  @Override
  public void onFinishInputView(boolean finishing) {
    active = false;
    generation++;
    if (frame != null) frame.removeAllViews();
    super.onFinishInputView(finishing);
  }

  @Override
  public void onFinishInput() {
    active = false;
    generation++;
    super.onFinishInput();
  }

  private void switchBack() {
    if (android.os.Build.VERSION.SDK_INT < 28 || !switchToPreviousInputMethod())
      getSystemService(InputMethodManager.class).showInputMethodPicker();
  }

  // A keyboard switch may change the foreground conversation. Require a fresh tap to insert.
  private void confirm(Sticker s) {
    if (frame == null) return;
    int session = generation;
    frame.removeAllViews();
    LinearLayout box = ui.box(true);
    box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
    ImageView image = new ImageView(this);
    image.setContentDescription(s.tags);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    ui.block(box, image, ui.dp(145));
    Pictures.show(image, null, s.uri, 540, true);
    LinearLayout row = ui.box(false);
    ui.fill(row, ui.button("返回搜图", SOFT, INK, v -> showGrid()), ui.dp(44));
    ui.gap(row, 10);
    ui.fill(
        row,
        ui.button(
            "插入当前对话",
            VIOLET,
            WHITE,
            v -> {
              v.setEnabled(false);
              Pocket p = Pocket.get(this);
              p.reads.execute(
                  () -> {
                    boolean exists = p.catalog.exists(s);
                    p.main.post(
                        () -> {
                          if (session != generation || !active) return;
                          if (!exists) {
                            ui.toast("图片已移除");
                            showGrid();
                            return;
                          }
                          pick(s, session);
                          v.setEnabled(true);
                        });
                  });
            }),
        ui.dp(44));
    ui.gap(box, 10);
    box.addView(row);
    frame.addView(box, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
  }

  private void showGrid() {
    if (frame == null) return;
    frame.removeAllViews();
    LinearLayout content = ui.box(true);
    int session = generation;
    if (chatReady()) {
      SearchPanel panel =
          new SearchPanel(
              this, true, true, s -> pick(s, session), this::preview, () -> requestHideSelf(0));
      ui.block(
          content,
          panel,
          ui.dp(Math.min(302, getResources().getConfiguration().screenHeightDp * 42 / 100)));
    } else {
      TextView title = ui.text("请在 QQ 或微信聊天框使用图片键盘", 15, MUTED, false);
      title.setGravity(Gravity.CENTER);
      ui.block(content, title, ui.dp(64));
    }
    ui.block(content, ui.button("切回打字键盘", TINT, VIOLET, v -> switchBack()), ui.dp(45));
    frame.addView(content, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
  }

  private void preview(Sticker sticker) {
    preview(sticker, false);
  }

  private void preview(Sticker sticker, boolean refused) {
    frame.removeAllViews();
    frame.addView(
        Actions.preview(ui, sticker, this::showGrid, () -> requestHideSelf(0), refused),
        new FrameLayout.LayoutParams(MATCH_PARENT, ui.dp(318)));
  }
}
