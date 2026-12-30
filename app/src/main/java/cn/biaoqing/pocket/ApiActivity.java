package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** Edits one provider locally. Saving never makes a request. */
public final class ApiActivity extends Screen {
  private EditText address, key, model;
  private TextView save, test, status, clear, show, restoreBatch;
  private OcrClient running;
  private AlertDialog confirm;
  private boolean busy;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    LinearLayout root = ui.box(true);
    LinearLayout header = ui.pageHeading(this, R.string.api_title, R.id.api_back);
    save = ui.button(getString(R.string.save), VIOLET, WHITE, v -> submit(false));
    save.setId(R.id.api_save);
    header.addView(save);
    ui.block(root, header, WRAP_CONTENT);
    ScrollView scroll = new ScrollView(this);
    LinearLayout body = ui.box(true);
    ui.gap(body, 16);
    LinearLayout card = ui.box(true);
    card.setBackground(ui.round(WHITE, 20));
    int pad = ui.dp(16);
    card.setPadding(pad, pad, pad, pad);
    ui.block(body, card, WRAP_CONTENT);
    address = field(card, R.string.api_address, R.id.api_address, "https://example.com/v1");
    address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    address.setText(pocket.ocr.address());
    ui.gap(card, 16);
    key =
        field(
            card,
            R.string.api_key,
            R.id.api_key,
            getString(pocket.ocr.configured() ? R.string.api_saved_key : R.string.api_input_key));
    key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    key.setSaveEnabled(false);
    key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    key.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    show = ui.button(getString(R.string.api_show), 0, VIOLET, v -> toggleKey());
    show.setTextSize(13);
    show.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    ((LinearLayout) key.getParent()).addView(show);
    ui.gap(card, 16);
    model = field(card, R.string.api_model, R.id.api_model, getString(R.string.api_model_hint));
    model.setText(pocket.ocr.model());
    model.setImeOptions(EditorInfo.IME_ACTION_DONE);
    ui.gap(card, 12);
    ui.block(card, ui.text(getString(R.string.api_protocol), 13, MUTED, false), WRAP_CONTENT);
    ui.gap(card, 16);
    test = ui.button(getString(R.string.api_test), TINT, VIOLET, v -> submit(true));
    test.setId(R.id.api_test);
    test.setMinHeight(ui.dp(48));
    ui.block(card, test, WRAP_CONTENT);
    status = ui.text("", 14, VIOLET, true);
    status.setId(R.id.api_status);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    status.setPadding(0, ui.dp(12), 0, 0);
    status.setVisibility(View.GONE);
    ui.block(card, status, WRAP_CONTENT);
    for (EditText input : new EditText[] {address, key, model})
      ui.change(input, () -> status.setVisibility(View.GONE));
    ui.gap(body, 14);
    TextView help = ui.text(getString(R.string.api_privacy), 14, MUTED, false);
    help.setLineSpacing(ui.dp(4), 1);
    help.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    ui.block(body, help, WRAP_CONTENT);
    ui.gap(body, 10);
    restoreBatch =
        ui.button(
            getString(R.string.batch_restore_prompt),
            TINT,
            VIOLET,
            v -> {
              pocket.ocr.setAutomaticBatch(false);
              v.setVisibility(View.GONE);
              ui.toast(getString(R.string.batch_prompt_restored));
            });
    restoreBatch.setId(R.id.batch_restore_prompt);
    restoreBatch.setVisibility(pocket.ocr.automaticBatch() ? View.VISIBLE : View.GONE);
    ui.block(body, restoreBatch, WRAP_CONTENT);
    clear = ui.button(getString(R.string.api_clear), 0, 0xffb13033, v -> clearSettings());
    clear.setId(R.id.api_clear);
    clear.setVisibility(pocket.ocr.configured() ? View.VISIBLE : View.GONE);
    ui.block(body, clear, WRAP_CONTENT);
    scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
    ui.weight(root, scroll);
    ui.root(this, root);
  }

  private EditText field(LinearLayout card, int label, int id, String placeholder) {
    TextView title = ui.text(getString(label), 16, INK, true);
    title.setLabelFor(id);
    card.addView(title);
    ui.gap(card, 8);
    LinearLayout row = ui.box(false);
    row.setBackground(ui.round(BG, 14));
    EditText input = ui.input(placeholder);
    input.setId(id);
    input.setTextSize(15);
    input.setMinHeight(ui.dp(50));
    input.setPadding(ui.dp(12), ui.dp(8), ui.dp(8), ui.dp(8));
    input.setImeOptions(EditorInfo.IME_ACTION_NEXT);
    ui.fill(row, input, WRAP_CONTENT);
    ui.block(card, row, WRAP_CONTENT);
    return input;
  }

  private void toggleKey() {
    boolean masked = key.getTransformationMethod() != null;
    key.setTransformationMethod(masked ? null : PasswordTransformationMethod.getInstance());
    key.setSelection(key.length());
    show.setText(masked ? R.string.api_hide : R.string.api_show);
  }

  private void clearSettings() {
    confirm =
        new AlertDialog.Builder(this)
            .setTitle(R.string.api_clear)
            .setMessage(R.string.api_clear_notice)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(
                R.string.api_clear,
                (d, i) -> {
                  pocket.ocr.clear();
                  finish();
                })
            .show();
  }

  private void setBusy(boolean active) {
    busy = active;
    for (View v : new View[] {address, key, model, show, save, test, clear, restoreBatch})
      v.setEnabled(!active);
    save.setAlpha(active ? .5f : 1);
  }

  private void report(int message) {
    status.setVisibility(View.VISIBLE);
    status.setText(message);
    status.setTextColor(
        message == R.string.api_success || message == R.string.api_testing ? VIOLET : 0xffb13033);
  }

  private void submit(boolean testing) {
    if (busy) return;
    String base = address.getText().toString().trim(),
        name = model.getText().toString().trim(),
        token = key.getText().toString().trim();
    int error = pocket.ocr.validate(base, name, token);
    if (error != 0) {
      report(error);
      return;
    }
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(key.getWindowToken(), 0);
    setBusy(true);
    OcrClient client = testing ? pocket.newOcrClient.get() : null;
    running = client;
    if (testing) report(R.string.api_testing);
    else status.setVisibility(View.GONE);
    pocket.images.execute(
        () -> {
          int message = 0;
          try {
            if (testing) client.test(base, name, token);
            else pocket.ocr.save(base, name, token);
          } catch (OcrClient.Failure problem) {
            message = problem.message;
          } catch (Exception problem) {
            message = testing ? R.string.api_error : R.string.api_save_error;
          }
          int result = message;
          pocket.main.post(
              () -> {
                if (isDestroyed() || isFinishing()) return;
                running = null;
                setBusy(false);
                if (result != 0) report(result);
                else if (testing) report(R.string.api_success);
                else finish();
              });
        });
  }

  @Override
  protected void onDestroy() {
    if (running != null) running.cancel();
    if (confirm != null) confirm.dismiss();
    super.onDestroy();
  }
}
