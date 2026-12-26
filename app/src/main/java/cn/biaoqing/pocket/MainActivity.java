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
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.InputStream;

public final class MainActivity extends Screen {
  private static final int PHOTO = 20, PACK = 21;
  private SearchPanel gallery;
  private TextView toggle, add, state;
  private boolean askingOverlay;
  private final Runnable update = this::status;

  @Override
  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    askingOverlay = saved != null && saved.getBoolean("asking");
    LinearLayout root = ui.box(true), header = ui.box(false);
    header.addView(ui.logo(R.drawable.logo), ui.dp(39), ui.dp(39));
    ui.gap(header, 8);
    TextView name = ui.text("表情口袋", 22, INK, true);
    name.setSingleLine();
    ui.fill(header, name, ui.dp(50));
    TextView more = ui.button("•••", SOFT, INK, v -> settings());
    more.setPadding(0, 0, 0, 0);
    more.setSingleLine();
    more.setContentDescription("使用说明和图片键盘");
    header.addView(more, ui.dp(44), ui.dp(44));
    ui.gap(header, 7);
    add = ui.button("＋ 保存", VIOLET, WHITE, v -> menu());
    header.addView(add);
    root.addView(header);
    ui.gap(root, 15);
    LinearLayout banner = ui.box(false);
    banner.setBackground(ui.round(INK, 19));
    banner.setPadding(ui.dp(15), ui.dp(13), ui.dp(12), ui.dp(13));
    LinearLayout title = ui.box(true);
    state = ui.text("", 16, WHITE, true);
    title.addView(state);
    ui.gap(title, 5);
    title.addView(ui.text("聊天时轻触图标搜标签", 13, 0xffd9d5f1, false));
    ui.fill(banner, title, WRAP_CONTENT);
    ui.gap(banner, 5);
    toggle = ui.button("开启", GOLD, INK, v -> changeBubble());
    banner.addView(toggle);
    root.addView(banner);
    ui.gap(root, 16);
    gallery =
        new SearchPanel(
            this,
            false,
            false,
            s -> startActivity(SaveActivity.editIntent(this, s)),
            s -> Actions.open(this, s),
            () -> {});
    ui.weight(root, gallery);
    ui.root(this, root);
    status();
    if (saved != null) gallery.query.setText(saved.getString("q", ""));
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
      if (Settings.canDrawOverlays(this)) startBubble();
      else ui.toast("请允许表情口袋显示在其他应用上层");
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
    add.setText(pocket.importing ? "导入中" : "＋ 保存");
  }

  private void changeBubble() {
    if (BubbleService.running) {
      stopService(new Intent(this, BubbleService.class));
      return;
    }
    if (Settings.canDrawOverlays(this)) {
      startBubble();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("允许显示悬浮球")
        .setMessage("在系统设置里为「表情口袋」允许显示在其他应用上层。返回后将显示可拖动的搜图图标，随时可以在这里关闭。")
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

  private void startBubble() {
    try {
      startForegroundService(new Intent(this, BubbleService.class));
    } catch (RuntimeException e) {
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
        .setTitle("保存表情")
        .setItems(
            new String[] {"选一张图片并添加标签", "导入表情口袋标签包（ZIP）"},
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
          .setTitle("导入带标签的表情？")
          .setMessage("包里的原图会保存到系统「表情包」相册。同一张已登记图片只合并标签。请保留此页面直到导入结束。")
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
                (in, name, tags, hash, index, total) -> {
                  try (Incoming item = Incoming.read(app, in)) {
                    if (!hash.equals(item.digest) || Tags.join(tags).isEmpty())
                      throw new java.io.IOException("文件与标签不匹配");
                    if (app.catalog.save(item, tags)) stats[0]++;
                    else stats[1]++;
                  }
                });
            result = "新增 " + stats[0] + " 张，合并 " + stats[1] + " 张";
          } catch (Exception e) {
            result = "导入已停止，已处理 " + (stats[0] + stats[1]) + " 张。请检查标签包和存储空间";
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

  private void settings() {
    new AlertDialog.Builder(this)
        .setTitle("表情口袋")
        .setItems(
            new String[] {"使用说明", "点发方式", "启用图片键盘（可选）", "切换输入法"},
            (d, i) -> {
              if (i == 0) instructions();
              else if (i == 1) quickSettings();
              else if (i == 2) keyboard();
              else getSystemService(InputMethodManager.class).showInputMethodPicker();
            })
        .setNegativeButton("关闭", null)
        .show();
  }

  private void quickSettings() {
    new AlertDialog.Builder(this)
        .setTitle("点发方式")
        .setSingleChoiceItems(
            new String[] {"先让开悬浮窗，再启动拖放（默认）", "立即启动拖放，再让开悬浮窗"},
            BubbleService.yieldFirst(this) ? 0 : 1,
            (dialog, choice) -> {
              getSharedPreferences("bubble", 0)
                  .edit()
                  .putBoolean(BubbleService.YIELD_FIRST, choice == 0)
                  .apply();
              dialog.dismiss();
              ui.toast("下次展开悬浮球时生效");
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void instructions() {
    new AlertDialog.Builder(this)
        .setTitle("存图和找图")
        .setMessage(
            "在 QQ 或微信打开图片，用「其他应用打开」或系统分享选择「保存到表情口袋」，添加标签后保存。\n\n"
                + "图片放在系统「表情包」相册。只搜本应用登记的图，移到回收站后隐藏。卸载会丢失本地标签，原图留在相册。\n\n"
                + "打开聊天后搜索标签。选「点发」后点图片，面板让开时原地松手。请先核对下方会话，按下就开始投放，翻页只用按钮。此模式在本次悬浮球运行期间保留，锁屏重置。\n\n"
                + "若原地点击无效，试着轻滑一点再松手，或从菜单切换「点发方式」。「QQ 分享」仍需选人。\n\n"
                + "要尝试插入当前聊天框，可在菜单启用图片键盘。接收方决定能否贴图和是否需要确认。")
        .setPositiveButton("知道了", null)
        .show();
  }

  private void keyboard() {
    new AlertDialog.Builder(this)
        .setTitle("可选的图片键盘")
        .setMessage(
            "在系统中启用「表情口袋 · 图片键盘」，回到 QQ 或微信聊天框，用系统输入法切换键选中它。点标签筛选，再点图片尝试插入。\n\n"
                + "仅对 QQ 和微信提交图片，不读取聊天文字。若未接收，QQ 显示分享选项，微信尝试复制。需要打字时请点「切回打字键盘」。")
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "打开输入法设置",
            (d, i) -> {
              try {
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
              } catch (ActivityNotFoundException e) {
                ui.toast("请在系统设置中搜索「输入法」");
              }
            })
        .show();
  }
}
