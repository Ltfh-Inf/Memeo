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
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public final class MainActivity extends Screen {
  private static final int PHOTO = 20, PACK = 21;
  private SearchPanel gallery;
  private final LinkedHashMap<Uri, Sticker> checked = new LinkedHashMap<>();
  private LinearLayout header, selectionBar;
  private TextView selectionCount;
  private TextView toggle, state;
  private ImageButton add;
  private ProgressBar importProgress;
  private boolean askingOverlay;
  private final Runnable update = this::status;

  @Override
  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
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
    more.setContentDescription("使用说明");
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
    title.addView(ui.text("轻触悬浮球搜标签或描述", 13, 0xffd9d5f1, false));
    ui.fill(banner, title, WRAP_CONTENT);
    ui.gap(banner, 5);
    toggle = ui.button("开启", GOLD, INK, v -> changeBubble());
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
    TextView cancel =
        ui.button(getString(android.R.string.cancel), SOFT, INK, v -> cancelSelection());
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
    updateImportProgress();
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
    add = ui.iconButton(R.drawable.ic_add, R.string.add_sticker, v -> menu());
    add.setId(R.id.add_sticker);
    add.setBackgroundResource(R.drawable.add_background);
    add.setElevation(ui.dp(7));
    FrameLayout.LayoutParams place =
        new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    place.bottomMargin = margin;
    screen.addView(add, place);
    importProgress = new ProgressBar(this);
    importProgress.setId(R.id.import_progress);
    importProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    importProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(WHITE));
    importProgress.setElevation(ui.dp(8));
    int spinner = ui.dp(26);
    FrameLayout.LayoutParams center = new FrameLayout.LayoutParams(spinner, spinner, place.gravity);
    center.bottomMargin = margin + (size - spinner) / 2;
    screen.addView(importProgress, center);
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putBoolean("asking", askingOverlay);
    out.putString("q", gallery.query.getText().toString());
    super.onSaveInstanceState(out);
  }

  @Override
  protected void onStart() {
    super.onStart();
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
  protected void onResume() {
    super.onResume();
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
    state.setText(BubbleService.running ? "悬浮球已开启" : "悬浮搜图");
    toggle.setText(BubbleService.running ? "关闭" : "开启");
    toggle.setContentDescription(BubbleService.running ? "关闭悬浮球" : "开启悬浮球");
    add.setEnabled(!pocket.importing);
    add.setImageResource(pocket.importing ? 0 : R.drawable.ic_add);
    add.setContentDescription(
        getString(pocket.importing ? R.string.importing : R.string.add_sticker));
    updateImportProgress();
  }

  private void updateImportProgress() {
    importProgress.setVisibility(pocket.importing && !selecting() ? View.VISIBLE : View.GONE);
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
        .setTitle("允许显示悬浮球")
        .setMessage(getString(R.string.overlay_explanation, getString(R.string.app_name)))
        .setPositiveButton(
            "去设置",
            (d, i) -> {
              askingOverlay = true;
              try {
                startActivity(
                    new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
              } catch (ActivityNotFoundException e) {
                askingOverlay = false;
                ui.toast("请在系统设置中搜索「悬浮窗」");
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void startFromButton() {
    if (!BubbleService.startIfAllowed(this)) {
      ui.toast("系统未允许启动悬浮球，请重试");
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

  private void menu() {
    new AlertDialog.Builder(this)
        .setTitle(R.string.add_sticker)
        .setItems(
            new String[] {"选图并填写标签或描述", "导入表情包（ZIP）"},
            (d, i) -> {
              Intent open =
                  new Intent(Intent.ACTION_OPEN_DOCUMENT)
                      .addCategory(Intent.CATEGORY_OPENABLE)
                      .setType(i == 0 ? "image/*" : "*/*");
              try {
                startActivityForResult(open, i == 0 ? PHOTO : PACK);
              } catch (ActivityNotFoundException e) {
                ui.toast("没有可用的文件选择器");
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  @Override
  protected void onActivityResult(int code, int result, Intent intent) {
    super.onActivityResult(code, result, intent);
    if (result != RESULT_OK || intent == null || intent.getData() == null) return;
    Uri uri = intent.getData();
    if (!"content".equals(uri.getScheme())) return;
    if (code == PHOTO) {
      startActivity(
          new Intent(this, SaveActivity.class)
              .setAction(Intent.ACTION_VIEW)
              .setDataAndType(uri, "image/*")
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    } else if (code == PACK) {
      new AlertDialog.Builder(this)
          .setTitle("导入表情包？")
          .setMessage("图片会保存到系统相册「memeo」。重复图片的标签和描述会被包里的内容覆盖，留空的字段也会清空。请保留此页面直到导入结束。")
          .setNegativeButton("取消", null)
          .setPositiveButton("导入", (d, i) -> withAlbum(() -> importPack(uri)))
          .show();
    }
  }

  private void importPack(Uri uri) {
    if (pocket.importing) return;
    pocket.importing = true;
    status();
    Pocket app = pocket;
    app.writes.execute(
        () -> {
          int[] stats = {0, 0};
          String result;
          try (InputStream raw = app.getContentResolver().openInputStream(uri)) {
            PocketArchive.read(
                raw,
                (in, name, tags, description, hash, index, total) -> {
                  try (Incoming item = Incoming.read(app, in)) {
                    if (!hash.equals(item.digest)) throw new java.io.IOException("文件与索引不匹配");
                    if (app.catalog.save(item, tags, description)) stats[0]++;
                    else stats[1]++;
                  }
                });
            result = "新增 " + stats[0] + " 张，更新 " + stats[1] + " 张";
          } catch (Exception e) {
            result = "导入已停止，已处理 " + (stats[0] + stats[1]) + " 张。请检查表情包和存储空间";
          }
          final String message = result;
          app.main.post(
              () -> {
                app.importing = false;
                app.changed();
                Toast.makeText(app, message, Toast.LENGTH_LONG).show();
              });
        });
  }

  private void instructions() {
    new AlertDialog.Builder(this)
        .setTitle(R.string.app_name)
        .setMessage(
            "保存表情时，在图片的「其他应用打开」或系统分享里选择「"
                + getString(R.string.save_to_app)
                + "」。标签和描述至少填一项。多个标签用空格分隔。重复保存会覆盖原有标签和描述。\n\n"
                + "点主页图片可编辑。长按进入多选，再点图片勾选或取消。切换搜索时保留已选项。点右上角「删除」并确认，会永久删除所选图片的相册副本和使用记录。其他文件夹里的原图不受影响。\n\n"
                + "授予悬浮窗权限后，打开主页或手机重启解锁时会自动开启悬浮球。若手机有自启动管理，请允许「"
                + getString(R.string.app_name)
                + "」自启动。主页和通知栏可以临时关闭悬浮球。\n\n"
                + "点悬浮球查看常用标签和最常用的 "
                + StickerGrid.PAGE_SIZE
                + " 张表情。搜索框留空，点「下一页」就能继续浏览全部表情。输入关键词可同时搜索标签和描述，多个词用空格分开。收起键盘可查看完整面板。长按表情可放大预览，保持按住并滑到其他表情可切换，松手关闭。要发送时，按下后直接轻滑，等面板让开再在聊天区松手。想取消就拖到底部，看到「松手取消发送」再松手。\n\n"
                + "图片保存在系统相册「memeo」。删除或移出该目录的图片不再显示。卸载会移除本地标签和描述。")
        .setPositiveButton("知道了", null)
        .show();
  }
}
