package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.widget.*;

/** One explicit OCR attempt. Both editors keep proposals separate from the editable draft. */
final class OcrRetry {
  static final class State {
    String digest, proposal, previous, applied;

    void forgetUndo() {
      previous = applied = null;
    }
  }

  private final SaveActivity host;
  private final Ui ui;
  private final EditText input;
  private final TextView run, hint, undo, result;
  private final LinearLayout info, compare;
  private final ProgressBar spinner;
  private State state;
  private Uri uri;
  private boolean online;
  private String address, model;
  private TextScan job;
  private int notice;

  OcrRetry(SaveActivity host, EditText input, LinearLayout header, LinearLayout container) {
    this.host = host;
    this.input = input;
    ui = host.ui;
    run =
        ui.button(
            host.getString(R.string.ocr_retry),
            TINT,
            VIOLET,
            v -> {
              if (!input.isEnabled() || state == null) return;
              if (job != null) {
                cancel();
                notice = 0;
                render();
              } else start();
            });
    run.setId(R.id.ocr_retry);
    run.setTextSize(14);
    run.setMinHeight(ui.dp(42));
    run.setPadding(ui.dp(11), ui.dp(4), ui.dp(11), ui.dp(4));
    run.setCompoundDrawablePadding(ui.dp(5));
    header.addView(run);
    info = ui.box(false);
    info.setMinimumHeight(ui.dp(38));
    spinner = new ProgressBar(host, null, 0, R.style.OcrSpinner);
    spinner.setId(R.id.ocr_retry_spinner);
    spinner.setIndeterminate(true);
    spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(VIOLET));
    info.addView(spinner, ui.dp(16), ui.dp(16));
    hint = ui.text("", 13, MUTED, false);
    hint.setId(R.id.ocr_retry_status);
    hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    ui.fill(info, hint, WRAP_CONTENT);
    undo =
        ui.button(
            host.getString(R.string.ocr_undo),
            0,
            VIOLET,
            v -> {
              if (state == null || state.previous == null) return;
              String before = state.previous;
              state.forgetUndo();
              replace(before);
              notice = R.string.ocr_restored;
              render();
            });
    undo.setId(R.id.ocr_undo);
    undo.setTextSize(13);
    undo.setPadding(ui.dp(8), 0, 0, 0);
    info.addView(undo);
    ui.block(container, info, WRAP_CONTENT);

    compare = ui.box(true);
    compare.setBackground(ui.round(TINT, 16));
    int pad = ui.dp(12);
    compare.setPadding(pad, pad, pad, pad);
    compare.addView(ui.text(host.getString(R.string.ocr_new_text), 14, VIOLET, true));
    ui.gap(compare, 4);
    result = ui.text("", 17, INK, false);
    result.setId(R.id.ocr_candidate);
    result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    ui.block(compare, result, WRAP_CONTENT);
    ui.gap(compare, 10);
    LinearLayout buttons = ui.box(false);
    TextView keep = ui.button(host.getString(R.string.ocr_keep), WHITE, INK, v -> discard());
    keep.setId(R.id.ocr_keep);
    TextView accept = ui.button(host.getString(R.string.ocr_apply), VIOLET, WHITE, v -> apply());
    accept.setId(R.id.ocr_apply);
    ui.fill(buttons, keep, WRAP_CONTENT);
    ui.gap(buttons, 8);
    ui.fill(buttons, accept, WRAP_CONTENT);
    ui.block(compare, buttons, WRAP_CONTENT);
    ui.block(container, compare, WRAP_CONTENT);
    ui.change(
        input,
        () -> {
          if (state == null) return;
          if (!input.getText().toString().equals(state.applied)) state.forgetUndo();
          // Once the user has typed the suggestion themselves, don't bring it back on another edit.
          if (state.proposal != null && state.proposal.equals(current())) state.proposal = null;
          notice = 0;
          render();
        });
  }

  void bind(Uri image, String digest, boolean allowOnline, State draft) {
    detach();
    uri = image;
    run.setEnabled(true);
    state = draft;
    if (state.digest != null && digest != null && !digest.equals(state.digest)) {
      state.proposal = null;
      state.forgetUndo();
    }
    if (digest != null) state.digest = digest;
    if (!input.getText().toString().equals(state.applied)) state.forgetUndo();
    online = allowOnline && host.pocket.ocr.online();
    if (online) {
      address = host.pocket.ocr.address();
      model = host.pocket.ocr.model();
    }
    notice = 0;
    render();
  }

  private void start() {
    OcrSettings settings = host.pocket.ocr;
    if (online
        && (!settings.online()
            || !settings.address().equals(address)
            || !settings.model().equals(model))) {
      notice = R.string.ocr_retry_failed;
      render();
      return;
    }
    state.proposal = null;
    TextScan active = new TextScan(host.pocket);
    job = active;
    notice = 0;
    render();
    active.retry(
        uri,
        state.digest,
        online,
        () -> {
          if (job != active || state == null || host.isFinishing() || host.isDestroyed()) return;
          job = null;
          TextScan.Result answer = active.results.get(uri);
          // Re-read the draft now: the user may have typed or cleared it during recognition.
          String description = current();
          if (answer == null || answer.digest == null) notice = R.string.ocr_retry_failed;
          else if (answer.text.isEmpty()) notice = R.string.ocr_retry_empty;
          else if (answer.text.equals(description)) notice = R.string.ocr_retry_same;
          else {
            state.digest = answer.digest;
            state.proposal = answer.text;
            if (description.isEmpty()) {
              apply();
              return;
            }
          }
          render();
          if (hasProposal())
            compare.post(
                () -> {
                  if (state != null && compare.isShown())
                    compare.requestRectangleOnScreen(
                        new android.graphics.Rect(0, 0, compare.getWidth(), compare.getHeight()),
                        false);
                });
        });
  }

  private String current() {
    return Tags.cleanDescription(input.getText().toString());
  }

  boolean hasProposal() {
    return state != null && state.proposal != null && !state.proposal.equals(current());
  }

  void discard() {
    if (state == null) return;
    state.proposal = null;
    notice = R.string.ocr_kept;
    render();
  }

  private void apply() {
    if (!hasProposal() || !input.isEnabled()) return;
    state.previous = input.getText().toString();
    state.applied = state.proposal;
    state.proposal = null;
    replace(state.applied);
    render();
  }

  private void replace(String text) {
    input.setText(text);
    input.setSelection(input.length());
  }

  private void render() {
    boolean busy = job != null, has = hasProposal();
    run.setVisibility(has ? View.GONE : View.VISIBLE);
    run.setText(busy ? R.string.ocr_retry_cancel : R.string.ocr_retry);
    run.setCompoundDrawablesRelativeWithIntrinsicBounds(
        busy ? 0 : R.drawable.ic_ocr_retry, 0, 0, 0);
    spinner.setVisibility(busy ? View.VISIBLE : View.GONE);
    info.setVisibility(has ? View.GONE : View.VISIBLE);
    compare.setVisibility(has ? View.VISIBLE : View.GONE);
    if (has) {
      result.setText(highlight(current(), state.proposal));
      return;
    }
    boolean canUndo = state.previous != null;
    boolean filled = canUndo && Tags.cleanDescription(state.previous).isEmpty();
    undo.setText(filled ? R.string.ocr_undo_fill : R.string.ocr_undo);
    undo.setVisibility(!busy && canUndo ? View.VISIBLE : View.GONE);
    hint.setPadding(ui.dp(busy ? 7 : 1), ui.dp(7), 0, ui.dp(7));
    hint.setTextColor(busy ? VIOLET : MUTED);
    int label = online ? R.string.ocr_retry_online : R.string.ocr_retry_local;
    if (busy) label = R.string.ocr_recognizing;
    else if (notice != 0) label = notice;
    else if (canUndo) label = filled ? R.string.ocr_filled : R.string.ocr_applied;
    hint.setText(label);
  }

  private static CharSequence highlight(String before, String after) {
    int start = 0, end = after.length(), oldEnd = before.length();
    while (start < Math.min(end, oldEnd) && before.codePointAt(start) == after.codePointAt(start))
      start += Character.charCount(after.codePointAt(start));
    while (end > start
        && oldEnd > start
        && before.codePointBefore(oldEnd) == after.codePointBefore(end)) {
      int len = Character.charCount(after.codePointBefore(end));
      end -= len;
      oldEnd -= len;
    }
    SpannableString text = new SpannableString(after);
    if (start < end)
      text.setSpan(new ForegroundColorSpan(VIOLET), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    return text;
  }

  private void cancel() {
    if (job != null) job.stop();
    job = null;
  }

  void detach() {
    cancel();
    state = null;
    run.setEnabled(false);
    uri = null;
  }
}
