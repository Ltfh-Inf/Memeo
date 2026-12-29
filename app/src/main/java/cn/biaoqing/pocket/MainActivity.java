package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public final class MainActivity extends EntryActivity {
  private static final int PHOTO = 20, IMPORT_PHOTO = 21;
  private SearchPanel gallery;
  private Selection selection;
  private LinkedHashMap<Uri, Sticker> checked;
  private FrameLayout screen, home;
  private BatchEditor editor;
  private LinearLayout banner, actions, undoBar;
  private TextView selectAll, savedMessage;
  private LinearLayout header, selectionBar;
  private TextView selectionCount;
  private TextView toggle, state;
  private ImageButton add;
  private boolean askingOverlay;
  private boolean foreground;
  private UpdateSession updates;
  private UpdatePrompt updatePrompt;
  private AutoUpdates reminders;
  private final Runnable update = this::status;

  private record Retained(Selection selection, UpdateSession updates) {}

  @Override
  void createContent(Bundle saved) {
    askingOverlay = saved != null && saved.getBoolean("asking");
    if (getLastNonConfigurationInstance() instanceof Retained retained) {
      selection = retained.selection();
      updates = retained.updates();
    } else {
      selection = new Selection();
      updates = new UpdateSession(pocket.newUpdateClient);
    }
    reminders = new AutoUpdates(this);
    updatePrompt = new UpdatePrompt(this, updates, reminders);
    checked = selection.checked;
    LinearLayout root = ui.box(true);
    header = ui.box(false);
    header.addView(ui.logo(R.drawable.ic_meme_header), ui.dp(39), ui.dp(39));
    ui.gap(header, 8);
    TextView name = ui.text(getString(R.string.app_name), 22, INK, true);
    name.setSingleLine();
    ui.fill(header, name, ui.dp(50));
    TextView more = ui.button("?", SOFT, INK, v -> instructions());
    more.setPadding(0, 0, 0, 0);
    more.setSingleLine();
    more.setContentDescription(getString(R.string.help));
    header.addView(more, ui.dp(44), ui.dp(44));
    ui.gap(header, 7);
    ImageButton settings =
        ui.iconButton(
            R.drawable.ic_settings,
            R.string.settings,
            v -> startActivity(new Intent(this, SettingsActivity.class)));
    settings.setId(R.id.open_settings);
    header.addView(settings, ui.dp(44), ui.dp(44));
    root.addView(header);
    addSelectionBar(root);
    banner = ui.box(false);
    banner.setBackground(ui.round(INK, 19));
    banner.setPadding(ui.dp(15), ui.dp(13), ui.dp(12), ui.dp(13));
    LinearLayout title = ui.box(true);
    state = ui.text("", 16, WHITE, true);
    title.addView(state);
    ui.gap(title, 5);
    title.addView(ui.text(getString(R.string.search_tip), 13, 0xffd9d5f1, false));
    ui.fill(banner, title, WRAP_CONTENT);
    ui.gap(banner, 5);
    toggle = ui.button(getString(R.string.on), GOLD, INK, v -> changeBubble());
    banner.addView(toggle);
    LinearLayout.LayoutParams bannerPlace =
        new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
    bannerPlace.topMargin = ui.dp(15);
    root.addView(banner, bannerPlace);
    ui.gap(root, 16);
    gallery = new SearchPanel(this);
    ui.weight(root, gallery);
    addActions(root);
    screen = new FrameLayout(this);
    home = new FrameLayout(this);
    home.addView(root, MATCH_PARENT, MATCH_PARENT);
    addButton(home);
    screen.addView(home, MATCH_PARENT, MATCH_PARENT);
    ui.root(this, screen);
    if (saved != null) gallery.query.setText(saved.getString("q", ""));
    updateSelection();
    if (selection.draft != null) showEditor();
    selection.owner = this;
    if (selection.result != null) finishWrite();
  }

  private void addSelectionBar(LinearLayout root) {
    selectionBar = ui.box(false);
    TextView cancel = ui.button(getString(R.string.cancel), 0, MUTED, v -> cancelSelection());
    cancel.setId(R.id.cancel_selection);
    cancel.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    cancel.setPadding(0, 0, 0, 0);
    ui.fill(selectionBar, cancel, WRAP_CONTENT);
    selectionCount = ui.text("", 18, INK, true);
    selectionCount.setId(R.id.selection_count);
    selectionCount.setGravity(Gravity.CENTER);
    selectionCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    selectionBar.addView(selectionCount);
    selectAll = ui.button(getString(R.string.multi_all), 0, VIOLET, v -> toggleAll());
    selectAll.setId(R.id.multi_all);
    selectAll.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    selectAll.setPadding(0, 0, 0, 0);
    ui.fill(selectionBar, selectAll, WRAP_CONTENT);
    ui.block(root, selectionBar, WRAP_CONTENT);
  }

  private void addActions(LinearLayout root) {
    undoBar = ui.box(false);
    undoBar.setBackground(ui.round(INK, 16));
    undoBar.setPadding(ui.dp(14), ui.dp(3), ui.dp(3), ui.dp(3));
    savedMessage = ui.text("", 14, WHITE, false);
    savedMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    ui.fill(undoBar, savedMessage, WRAP_CONTENT);
    TextView undo =
        ui.button(
            getString(R.string.multi_undo),
            0,
            GOLD,
            v -> {
              if (selection.undo != null && !selection.busy) saveBatch(selection.undo, true);
            });
    undo.setId(R.id.multi_undo);
    undoBar.addView(undo);
    root.addView(undoBar);
    actions = ui.box(false);
    actions.setElevation(ui.dp(4));
    actions.setBackground(ui.round(WHITE, 20));
    actions.setPadding(0, ui.dp(4), 0, ui.dp(4));
    action(R.id.multi_tags, R.string.multi_tags, R.drawable.ic_edit_tags, () -> openEditor(true));
    action(
        R.id.multi_notes, R.string.multi_notes, R.drawable.ic_edit_notes, () -> openEditor(false));
    action(
        R.id.delete_selection,
        R.string.delete_selection,
        R.drawable.ic_trash,
        () -> {
          gallery.dismissTyping();
          confirmDelete(
              new ArrayList<>(checked.values()),
              removed -> {
                selection.undo = null;
                for (Sticker item : removed) checked.remove(item.uri);
                updateSelection();
              });
        });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
    lp.topMargin = ui.dp(10);
    root.addView(actions, lp);
  }

  private void action(int id, int label, int drawable, Runnable run) {
    if (actions.getChildCount() != 0) {
      View divider = new View(this);
      divider.setBackgroundColor(SOFT);
      actions.addView(divider, ui.dp(1), ui.dp(28));
    }
    TextView button =
        ui.button(
            getString(label),
            0,
            id == R.id.delete_selection ? 0xffba3044 : VIOLET,
            v -> {
              if (selecting() && !selection.busy) run.run();
            });
    button.setId(id);
    button.setTextSize(13);
    button.setCompoundDrawablesRelativeWithIntrinsicBounds(0, drawable, 0, 0);
    button.setCompoundDrawablePadding(ui.dp(5));
    button.setPadding(ui.dp(2), ui.dp(9), ui.dp(2), ui.dp(9));
    ui.fill(actions, button, WRAP_CONTENT);
  }

  private void openEditor(boolean tags) {
    if (editor != null) return;
    gallery.dismissTyping();
    selection.draft = new BatchEdit(checked.values(), tags);
    showEditor();
  }

  private void showEditor() {
    home.setVisibility(View.GONE);
    editor = new BatchEditor(this, selection.draft);
    screen.addView(editor, MATCH_PARENT, MATCH_PARENT);
    if (selection.busy) editor.saving();
  }

  void closeEditor() {
    if (selection.busy || editor == null) return;
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(screen.getWindowToken(), 0);
    screen.removeView(editor);
    editor = null;
    selection.draft = null;
    home.setVisibility(View.VISIBLE);
    screen.requestFocus();
    updateSelection();
  }

  // Keep large selections and the pending transaction out of Binder state. Attach only
  // the current activity so a rotation cannot lose the result or submit the edit twice.
  private static final class Selection {
    final LinkedHashMap<Uri, Sticker> checked = new LinkedHashMap<>();
    MainActivity owner;
    BatchEdit draft;
    BatchEdit.Plan undo, pending;
    boolean busy, reverting;
    Boolean result;

    void write(Pocket app, BatchEdit.Plan plan, boolean reverse) {
      busy = true;
      reverting = reverse;
      pending = plan;
      app.writes.execute(
          () -> {
            boolean done;
            try {
              done = app.catalog.editBatch(plan, reverse);
            } catch (java.io.IOException | RuntimeException failure) {
              done = false;
            }
            boolean ok = done;
            app.main.post(
                () -> {
                  result = ok;
                  if (owner != null) owner.finishWrite();
                  app.changed();
                });
          });
    }
  }

  void saveBatch(BatchEdit.Plan plan, boolean reverse) {
    if (selection.busy || plan.changes.isEmpty()) return;
    if (editor != null) editor.saving();
    selection.write(pocket, plan, reverse);
    updateSelection();
  }

  private void finishWrite() {
    boolean reverse = selection.reverting;
    BatchEdit.Plan plan = selection.pending;
    boolean ok = selection.result;
    selection.busy = false;
    selection.result = null;
    selection.pending = null;
    selection.undo = ok && !reverse ? plan : null;
    if (ok) {
      for (BatchEdit.Change change : plan.changes.values()) {
        checked.replace(change.before.uri, reverse ? change.before : change.after);
      }
      gallery.applyEdits(plan, reverse);
      if (reverse) ui.toast(getString(R.string.multi_undone));
    } else {
      ui.toast(getString(R.string.multi_conflict));
      gallery.refresh();
    }
    closeEditor();
    updateSelection();
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    return selection == null ? null : new Retained(selection, updates);
  }

  @Override
  protected void onDestroy() {
    if (updatePrompt != null) updatePrompt.destroy();
    if (selection != null && selection.owner == this) selection.owner = null;
    super.onDestroy();
  }

  boolean selecting() {
    return checked != null && !checked.isEmpty();
  }

  void toggleSelection(Sticker item) {
    if (selection.busy || editor != null) return;
    if (!selecting()) gallery.dismissTyping();
    if (checked.remove(item.uri) == null) checked.put(item.uri, item);
    updateSelection();
  }

  private void toggleAll() {
    if (selection.busy || !selecting()) return;
    gallery.dismissTyping();
    boolean clear = allChecked();
    for (int i = 0; i < gallery.grid.getCount(); i++) {
      Sticker item = (Sticker) gallery.grid.getItemAtPosition(i);
      if (clear) checked.remove(item.uri);
      else checked.put(item.uri, item);
    }
    updateSelection();
  }

  private boolean allChecked() {
    int total = gallery.grid.getCount();
    if (total == 0 || checked.size() < total) return false;
    for (int i = 0; i < total; i++)
      if (!checked.containsKey(((Sticker) gallery.grid.getItemAtPosition(i)).uri)) return false;
    return true;
  }

  void updateSelectAll() {
    if (!selecting()) return;
    selectAll.setText(allChecked() ? R.string.multi_none : R.string.multi_all);
    selectAll.setEnabled(!selection.busy && gallery.grid.getCount() > 0);
    selectAll.setAlpha(selectAll.isEnabled() ? 1f : .4f);
  }

  // Only an album refresh can invalidate a selection. Searching merely hides some rows.
  void reconcileSelection(List<Sticker> library) {
    if (!selecting()) return;
    int oldSize = checked.size();
    java.util.Set<Uri> valid = new java.util.HashSet<>();
    for (Sticker item : library) {
      Sticker previous = checked.get(item.uri);
      if (previous != null
          && previous.digest.equals(item.digest)
          && Objects.equals(previous.displayName, item.displayName)) {
        checked.put(item.uri, item);
        valid.add(item.uri);
      }
    }
    checked.keySet().retainAll(valid);
    if (oldSize != checked.size()) updateSelection();
  }

  private void updateSelection() {
    boolean active = selecting();
    banner.setVisibility(active ? View.GONE : View.VISIBLE);
    actions.setVisibility(active ? View.VISIBLE : View.GONE);
    actions.setAlpha(selection.busy ? .45f : 1f);
    if (!active && !selection.busy) selection.undo = null;
    undoBar.setVisibility(active && selection.undo != null ? View.VISIBLE : View.GONE);
    if (selection.undo != null) {
      BatchEdit.Plan plan = selection.undo;
      savedMessage.setText(
          selection.busy
              ? getString(R.string.saving)
              : getResources()
                  .getQuantityString(
                      plan.tags ? R.plurals.multi_tags_saved : R.plurals.multi_notes_saved,
                      plan.changes.size(),
                      plan.changes.size()));
    }
    header.setVisibility(active ? View.GONE : View.VISIBLE);
    selectionBar.setVisibility(active ? View.VISIBLE : View.GONE);
    selectionCount.setText(getString(R.string.selection_count, checked.size()));
    add.setVisibility(active ? View.GONE : View.VISIBLE);
    gallery.grid.setPadding(0, 0, 0, active ? 0 : ui.dp(78));
    gallery.showSelection(checked.keySet());
    updateSelectAll();
  }

  private void cancelSelection() {
    if (selection.busy) return;
    checked.clear();
    updateSelection();
  }

  @Override
  public void onBackPressed() {
    if (selection != null && selection.busy) return;
    if (editor != null) closeEditor();
    else if (selecting()) cancelSelection();
    else super.onBackPressed();
  }

  private void addButton(FrameLayout screen) {
    int size = ui.dp(60);
    int margin = ui.dp(6);
    // Photos scroll behind the button. At the end the last row can move fully above it.
    gallery.grid.setClipToPadding(false);
    add = ui.iconButton(R.drawable.ic_add, R.string.add_sticker, v -> pickPhoto());
    add.setId(R.id.add_sticker);
    add.setBackgroundResource(R.drawable.add_background);
    add.setElevation(ui.dp(7));
    FrameLayout.LayoutParams place =
        new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    place.bottomMargin = margin;
    screen.addView(add, place);
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putBoolean("asking", askingOverlay);
    if (gallery != null) out.putString("q", gallery.query.getText().toString());
    super.onSaveInstanceState(out);
  }

  @Override
  void startContent() {
    pocket.changes.add(update);
    // Returning from the permission screen is handled once in onResume.
    if (!askingOverlay) BubbleService.startIfAllowed(this);
  }

  @Override
  protected void onStop() {
    pocket.changes.remove(update);
    super.onStop();
  }

  @Override
  void resumeContent() {
    if (askingOverlay) {
      askingOverlay = false;
      if (Settings.canDrawOverlays(this)) startFromButton();
      else ui.toast(getString(R.string.allow_overlay, getString(R.string.app_name)));
    }
    if (BubbleService.running && !Settings.canDrawOverlays(this))
      stopService(new Intent(this, BubbleService.class));
    status();
    gallery.refresh();
    foreground = true;
    updatePrompt.resume();
    checkOnHome();
  }

  @Override
  protected void onPause() {
    foreground = false;
    if (updatePrompt != null) updatePrompt.pause();
    super.onPause();
  }

  @Override
  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (focused && foreground) {
      // A result may have arrived underneath a dialog or the floating panel.
      if (updates.state == UpdateSession.State.AVAILABLE) updatePrompt.resume();
      checkOnHome();
    }
  }

  boolean idleHome() {
    return foreground
        && hasWindowFocus()
        && !selecting()
        && editor == null
        && !selection.busy
        && !gallery.query.hasFocus()
        && gallery.query.length() == 0;
  }

  private void checkOnHome() {
    if (updates.state == UpdateSession.State.IDLE
        && idleHome()
        && reminders.reserve(System.currentTimeMillis())) updates.check();
  }

  private void status() {
    state.setText(
        BubbleService.running
            ? getString(R.string.bubble_running)
            : getString(R.string.bubble_label));
    toggle.setText(BubbleService.running ? getString(R.string.off) : getString(R.string.on));
    toggle.setContentDescription(
        BubbleService.running ? getString(R.string.bubble_stop) : getString(R.string.bubble_start));
  }

  private void changeBubble() {
    if (BubbleService.running) {
      stopService(new Intent(this, BubbleService.class));
      return;
    }
    if (Settings.canDrawOverlays(this)) {
      startFromButton();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle(getString(R.string.bubble_permission))
        .setMessage(getString(R.string.overlay_explanation, getString(R.string.app_name)))
        .setPositiveButton(
            getString(R.string.open_settings),
            (d, i) -> {
              askingOverlay = true;
              try {
                startActivity(
                    new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
              } catch (ActivityNotFoundException e) {
                askingOverlay = false;
                ui.toast(getString(R.string.find_overlay));
              }
            })
        .setNegativeButton(getString(R.string.cancel), null)
        .show();
  }

  private void startFromButton() {
    if (!BubbleService.startIfAllowed(this)) {
      ui.toast(getString(R.string.bubble_blocked));
      return;
    }
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        && !getPreferences(0).getBoolean("notifications", false)) {
      getPreferences(0).edit().putBoolean("notifications", true).apply();
      requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 77);
    }
  }

  private void pickPhoto() {
    if (!PhotoPicker.open(this, PHOTO)) ui.toast(getString(R.string.no_picker));
  }

  @Override
  protected void onActivityResult(int code, int result, Intent intent) {
    super.onActivityResult(code, result, intent);
    if (code != PHOTO || result != RESULT_OK || intent == null) return;
    List<Uri> selected;
    try {
      selected = Incoming.sources(intent, true);
    } catch (RuntimeException invalid) {
      ui.toast(getString(R.string.no_image));
      return;
    }
    if (selected.isEmpty()) return;
    Intent editor =
        new Intent(this, SaveActivity.class).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    if (selected.size() == 1) {
      editor.setAction(Intent.ACTION_VIEW).setDataAndType(selected.get(0), "image/*");
    } else {
      ClipData clip = ClipData.newRawUri(null, selected.get(0));
      for (int i = 1; i < selected.size(); i++) clip.addItem(new ClipData.Item(selected.get(i)));
      editor.setAction(Intent.ACTION_SEND_MULTIPLE).setType("image/*").setClipData(clip);
    }
    startActivityForResult(editor, IMPORT_PHOTO);
  }
}
