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
  private final LinkedHashMap<Uri, Sticker> checked = new LinkedHashMap<>();
  private LinearLayout header, selectionBar;
  private TextView selectionCount;
  private TextView toggle, state;
  private ImageButton add;
  private boolean askingOverlay;
  private final Runnable update = this::status;

  @Override
  void createContent(Bundle saved) {
    askingOverlay = saved != null && saved.getBoolean("asking");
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
    ui.gap(root, 15);
    LinearLayout banner = ui.box(false);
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
    root.addView(banner);
    ui.gap(root, 16);
    gallery = new SearchPanel(this);
    ui.weight(root, gallery);
    FrameLayout screen = new FrameLayout(this);
    screen.addView(root, MATCH_PARENT, MATCH_PARENT);
    addButton(screen);
    ui.root(this, screen);
    if (saved != null) gallery.query.setText(saved.getString("q", ""));
    if (getLastNonConfigurationInstance() instanceof List<?> retained) {
      for (Object entry : retained) if (entry instanceof Sticker item) checked.put(item.uri, item);
    }
    updateSelection();
  }

  private void addSelectionBar(LinearLayout root) {
    selectionBar = ui.box(false);
    TextView cancel = ui.button(getString(R.string.cancel), SOFT, INK, v -> cancelSelection());
    cancel.setId(R.id.cancel_selection);
    cancel.setMinWidth(ui.dp(81));
    selectionBar.addView(cancel);
    selectionCount = ui.text("", 18, INK, true);
    selectionCount.setId(R.id.selection_count);
    selectionCount.setGravity(Gravity.CENTER);
    selectionCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    ui.fill(selectionBar, selectionCount, WRAP_CONTENT);
    TextView remove =
        ui.button(
            getString(R.string.delete_selection),
            0xffffedf0,
            0xffba3044,
            v -> {
              if (!selecting()) return;
              gallery.dismissTyping();
              confirmDelete(
                  new ArrayList<>(checked.values()),
                  removed -> {
                    for (Sticker item : removed) checked.remove(item.uri);
                    updateSelection();
                  });
            });
    remove.setId(R.id.delete_selection);
    remove.setMinWidth(ui.dp(81));
    remove.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_trash, 0, 0, 0);
    remove.setCompoundDrawablePadding(ui.dp(5));
    selectionBar.addView(remove);
    ui.block(root, selectionBar, ui.dp(50));
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    return selecting() ? new ArrayList<>(checked.values()) : null;
  }

  boolean selecting() {
    return !checked.isEmpty();
  }

  void toggleSelection(Sticker item) {
    if (!selecting()) gallery.dismissTyping();
    if (checked.remove(item.uri) == null) checked.put(item.uri, item);
    updateSelection();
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
          && Objects.equals(previous.displayName, item.displayName)) valid.add(item.uri);
    }
    checked.keySet().retainAll(valid);
    if (oldSize != checked.size()) updateSelection();
  }

  private void updateSelection() {
    boolean active = selecting();
    header.setVisibility(active ? View.GONE : View.VISIBLE);
    selectionBar.setVisibility(active ? View.VISIBLE : View.GONE);
    selectionCount.setText(getString(R.string.selection_count, checked.size()));
    add.setVisibility(active ? View.GONE : View.VISIBLE);
    gallery.showSelection(checked.keySet());
  }

  private void cancelSelection() {
    checked.clear();
    updateSelection();
  }

  @Override
  public void onBackPressed() {
    if (selecting()) cancelSelection();
    else super.onBackPressed();
  }

  private void addButton(FrameLayout screen) {
    int size = ui.dp(60);
    int margin = ui.dp(6);
    // Photos scroll behind the button. At the end the last row can move fully above it.
    gallery.grid.setClipToPadding(false);
    gallery.grid.setPadding(0, 0, 0, size + margin + ui.dp(12));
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
    Intent open =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .setType("image/*");
    try {
      startActivityForResult(open, PHOTO);
    } catch (ActivityNotFoundException e) {
      ui.toast(getString(R.string.no_picker));
    }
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
