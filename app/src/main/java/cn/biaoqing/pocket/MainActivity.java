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

public final class MainActivity extends Screen {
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

  private void pickPhoto() {
    Intent open =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*");
    try {
      startActivityForResult(open, PHOTO);
    } catch (ActivityNotFoundException e) {
      ui.toast("没有可用的图片选择器");
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent intent) {
    super.onActivityResult(code, result, intent);
    if (code != PHOTO || result != RESULT_OK || intent == null) return;
    Uri uri = intent.getData();
    if (uri == null || !"content".equals(uri.getScheme())) return;
    // SaveActivity identifies our picker flow by the system-provided calling package.
    startActivityForResult(
        new Intent(this, SaveActivity.class)
            .setAction(Intent.ACTION_VIEW)
            .setDataAndType(uri, "image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        IMPORT_PHOTO);
  }

  private void instructions() {
    new AlertDialog.Builder(this)
        .setTitle(R.string.app_name)
        .setMessage(
            "点主页底部「＋」选择图片，也可以在「其他应用打开」或系统分享里选择「"
                + getString(R.string.save_to_app)
                + "」。标签和描述至少填一项。多个标签用空格分隔。重复保存会覆盖原有标签和描述。\n\n"
                + "从相册导入本机原图时，可选「复制」或「移动」。复制会保留原图，移动后原位置不再留副本。勾选「记住本次选择」并确定，以后会沿用该方式。可在「设置 →"
                + " 相册导入方式」中更改。点「保存」才会处理图片。QQ、微信和无法确认来源的图片会复制保存。\n\n"
                + "点主页图片可编辑。长按进入多选，再点图片勾选或取消。切换搜索时保留已选项。点右上角「删除」并确认，会永久删除所选图片和使用记录，包括移动进来的原图。\n\n"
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
