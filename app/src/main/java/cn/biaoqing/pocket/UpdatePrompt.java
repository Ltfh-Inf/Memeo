package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;
import static cn.biaoqing.pocket.UpdateSession.State.*;

import android.app.Dialog;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Localized UI and the two user-initiated handoffs, to GitHub or the Android installer. */
final class UpdatePrompt {
  private final Screen host;
  private final AutoUpdates reminders;
  private final Ui ui;
  private final UpdateSession session;
  private Dialog dialog;
  private UpdateSession.State displayed;
  private ProgressBar bar;
  private TextView counter;

  UpdatePrompt(InfoActivity host, UpdateSession session) {
    this(host, session, null);
  }

  UpdatePrompt(Screen host, UpdateSession session, AutoUpdates reminders) {
    this.host = host;
    this.session = session;
    this.reminders = reminders;
    ui = host.ui;
  }

  void resume() {
    session.observe(this::render);
  }

  void pause() {
    session.observe(null);
  }

  void destroy() {
    pause();
    dismiss();
    if (!host.isChangingConfigurations()) session.cancel();
  }

  private void dismiss() {
    if (dialog != null) dialog.dismiss();
    dialog = null;
    bar = null;
    counter = null;
    displayed = null;
  }

  private void render() {
    if (host.isFinishing() || host.isDestroyed()) return;
    UpdateSession.State state = session.state;
    if (reminders != null) {
      if (state == CHECKING) return;
      if (state == CURRENT
          || state == CHECK_ERROR
          || (state == AVAILABLE && !reminders.shouldShow(session.release))) {
        session.cancel();
        return;
      }
      // Never interrupt searching, editing or another window with a late result.
      if (state == AVAILABLE && host instanceof MainActivity home && !home.idleHome()) return;
    }
    if (state == CURRENT) {
      ui.toast(host.getString(R.string.update_current));
      session.cancel();
      return;
    }
    if (state == READY || (state == PERMISSION && canInstall())) {
      install();
      return;
    }
    if (dialog != null && displayed == state) {
      if (state == DOWNLOADING) progress();
      return;
    }
    dismiss();
    if (state == IDLE) return;
    displayed = state;
    build(state);
  }

  private void build(UpdateSession.State state) {
    dialog = new Dialog(host);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setCanceledOnTouchOutside(false);
    dialog.setOnCancelListener(
        d -> {
          if (d == dialog) {
            if (state == AVAILABLE && reminders != null)
              reminders.remindLater(System.currentTimeMillis());
            session.cancel();
          }
        });
    int title =
        switch (state) {
          case AVAILABLE -> R.string.update_found;
          case CHECKING -> R.string.update_checking;
          case DOWNLOADING -> R.string.update_downloading;
          case PERMISSION -> R.string.update_permission;
          case INSTALL -> R.string.update_ready;
          default -> R.string.update_failed;
        };
    dialog.setTitle(title);
    LinearLayout root = ui.box(true);
    root.setBackground(ui.round(WHITE, 26));
    int width = host.getResources().getConfiguration().screenWidthDp;
    int windowWidth = Math.min(378, width - (width < 360 ? 28 : 40));
    int pad = ui.dp(width < 360 ? 16 : 20);
    root.setPadding(pad, ui.dp(20), pad, ui.dp(12));
    LinearLayout header = ui.box(false);
    header.addView(ui.logo(R.drawable.ic_meme_cat), ui.dp(40), ui.dp(40));
    ui.gap(header, 12);
    LinearLayout labels = ui.box(true);
    labels.addView(ui.text(host.getString(title), 20, INK, true));
    MemeoRelease release = session.release;
    boolean reminder = state == AVAILABLE && reminders != null;
    if (release != null) {
      ui.gap(labels, 4);
      String subtitle = "v" + release.version;
      if (reminder) subtitle = "v" + BuildConfig.VERSION_NAME + " → " + subtitle;
      if (release.size > 0 && (state == AVAILABLE || state == DOWNLOADING)) {
        String details = size(release.size);
        if (reminder) details = details.replace(' ', '\u00a0');
        if (release.abi != null)
          details = ("arm64-v8a".equals(release.abi) ? "ARM64" : "ARM32") + " · " + details;
        subtitle += (reminder && width < 375 ? "\n" : " · ") + details;
      }
      labels.addView(ui.text(subtitle, reminder ? 13 : 14, VIOLET, true));
    }
    ui.fill(header, labels, WRAP_CONTENT);
    ui.block(root, header, WRAP_CONTENT);
    ui.gap(root, 16);
    LinearLayout content = ui.box(true);
    content.setBackground(ui.round(BG, 16));
    content.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
    if (state == CHECKING || state == DOWNLOADING) {
      bar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
      bar.setIndeterminate(state == CHECKING);
      bar.setId(R.id.update_progress);
      bar.setMax(100);
      ui.block(content, bar, ui.dp(12));
      ui.gap(content, 8);
      counter = ui.text(host.getString(R.string.update_contact), 14, MUTED, false);
      counter.setId(R.id.update_counter);
      ui.block(content, counter, WRAP_CONTENT);
      if (state == DOWNLOADING) progress();
    } else if (state == AVAILABLE) {
      Locale locale = host.getResources().getConfiguration().getLocales().get(0);
      String notes = release.notes(locale);
      if (release.sha256 == null) {
        int reason = release.noCompatibleApk ? R.string.update_no_abi : R.string.update_web_only;
        content.addView(ui.text(host.getString(reason), 14, VIOLET, true));
        ui.gap(content, 8);
      }
      TextView body =
          ui.text(
              notes.isEmpty() ? host.getString(R.string.update_no_notes) : notes,
              15,
              0xff47445e,
              false);
      body.setId(R.id.update_notes);
      body.setLineSpacing(ui.dp(5), 1);
      ui.block(content, body, WRAP_CONTENT);
    } else {
      int message =
          switch (state) {
            case PERMISSION -> R.string.update_permission_help;
            case INSTALL -> R.string.update_install_help;
            case INVALID -> R.string.update_invalid;
            case DOWNLOAD_ERROR -> R.string.update_download_error;
            case INSTALL_ERROR -> R.string.update_install_error;
            default -> R.string.update_check_error;
          };
      content.addView(ui.text(host.getString(message), 15, INK, false));
    }

    ScrollView scroll =
        new ScrollView(host) {
          @Override
          protected void onMeasure(int w, int h) {
            int max =
                ui.dp(
                    Math.min(
                        320, host.getResources().getConfiguration().screenHeightDp * 40 / 100));
            super.onMeasure(
                w,
                MeasureSpec.makeMeasureSpec(
                    Math.min(max, MeasureSpec.getSize(h)), MeasureSpec.AT_MOST));
          }
        };
    scroll.setId(R.id.update_scroll);
    scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);
    root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
    addActions(root, state, ui.dp(windowWidth) - 2 * pad);
    dialog.setContentView(root);
    Window window = dialog.getWindow();
    window.setBackgroundDrawableResource(android.R.color.transparent);
    window.setLayout(ui.dp(windowWidth), WRAP_CONTENT);
    window.setDimAmount(.32f);
    dialog.show();
  }

  private void addActions(LinearLayout root, UpdateSession.State state, int available) {
    MemeoRelease release = session.release;
    boolean reminder = state == AVAILABLE && reminders != null;
    TextView cancel =
        ui.button(
            host.getString(state == DOWNLOADING ? R.string.update_cancel : R.string.cancel),
            0,
            MUTED,
            v -> {
              if (reminder) {
                if (session.skipVersion) reminders.skip(release);
                else reminders.remindLater(System.currentTimeMillis());
              }
              session.cancel();
            });
    cancel.setId(R.id.update_cancel);
    if (reminder) {
      addSkipOption(root, cancel);
    } else ui.gap(root, 14);
    if (state != CHECKING && state != DOWNLOADING) {
      TextView web = button(R.id.update_web, R.string.update_web, false, this::openRelease);
      TextView action =
          switch (state) {
            case AVAILABLE ->
                release.sha256 != null
                    ? button(R.id.update_now, R.string.update_now, true, session::download)
                    : null;
            case CHECK_ERROR ->
                button(R.id.update_retry, R.string.update_retry, true, session::check);
            case DOWNLOAD_ERROR ->
                button(R.id.update_retry, R.string.update_retry, true, session::download);
            case PERMISSION ->
                button(R.id.update_allow, R.string.open_settings, true, this::openPermission);
            case INSTALL, INSTALL_ERROR ->
                button(R.id.update_install, R.string.update_install, true, this::install);
            default -> null;
          };
      int third = (available - ui.dp(16)) / 3;
      if (reminder
          && action != null
          && fits(web, third)
          && fits(action, third)
          && fits(cancel, third, host.getString(R.string.update_skip_confirm))
          && fits(cancel, third, host.getString(R.string.update_later))) {
        buttonRow(root, 8, cancel, web, action);
        return;
      }
      int half = (available - ui.dp(12)) / 2;
      if (action == null) {
        ui.block(root, web, WRAP_CONTENT);
      } else if (fits(web, half) && fits(action, half)) {
        buttonRow(root, 12, web, action);
      } else {
        ui.block(root, action, WRAP_CONTENT);
        ui.gap(root, 8);
        ui.block(root, web, WRAP_CONTENT);
      }
    }
    ui.block(root, cancel, WRAP_CONTENT);
  }

  private void addSkipOption(LinearLayout root, TextView cancel) {
    cancel.setMinHeight(ui.dp(48));
    cancel.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
    CheckBox skip = new CheckBox(host);
    skip.setId(R.id.update_skip);
    skip.setText(R.string.update_skip);
    skip.setTextColor(MUTED);
    skip.setTextSize(14);
    skip.setButtonTintList(android.content.res.ColorStateList.valueOf(VIOLET));
    skip.setMinHeight(ui.dp(48));
    skip.setChecked(session.skipVersion);
    cancel.setText(session.skipVersion ? R.string.update_skip_confirm : R.string.update_later);
    skip.setOnCheckedChangeListener(
        (button, checked) -> {
          session.skipVersion = checked;
          cancel.setText(checked ? R.string.update_skip_confirm : R.string.update_later);
        });
    ui.block(root, skip, WRAP_CONTENT);
  }

  private void buttonRow(LinearLayout root, int gap, TextView... actions) {
    LinearLayout row = ui.box(false);
    for (TextView action : actions) {
      if (row.getChildCount() > 0) ui.gap(row, gap);
      ui.fill(row, action, WRAP_CONTENT);
    }
    ui.block(root, row, WRAP_CONTENT);
  }

  private boolean fits(TextView button, int width) {
    return fits(button, width, button.getText().toString());
  }

  private boolean fits(TextView button, int width, String label) {
    return button.getPaint().measureText(label) + button.getPaddingLeft() + button.getPaddingRight()
        <= width;
  }

  private TextView button(int id, int text, boolean primary, Runnable click) {
    TextView button =
        ui.button(
            host.getString(text),
            primary ? VIOLET : TINT,
            primary ? WHITE : VIOLET,
            v -> click.run());
    button.setId(id);
    button.setMinHeight(ui.dp(48));
    button.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
    return button;
  }

  private String size(long n) {
    return String.format(Locale.ROOT, "%.2f MiB", n / 1048576.0);
  }

  private void progress() {
    long total = session.release.size;
    int percent = (int) (session.bytes * 100 / total);
    bar.setProgress(percent);
    counter.setText(
        percent == 100
            ? host.getString(R.string.update_verifying)
            : percent + "%    " + size(session.bytes) + " / " + size(total));
  }

  private void openRelease() {
    String href = session.release == null ? MemeoRelease.SITE + "/latest" : session.release.page;
    try {
      host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(href)));
      session.cancel();
    } catch (ActivityNotFoundException | SecurityException unavailable) {
      ui.toast(host.getString(R.string.update_no_browser));
    }
  }

  private boolean canInstall() {
    try {
      return host.getPackageManager().canRequestPackageInstalls();
    } catch (RuntimeException denied) {
      return false;
    }
  }

  private void openPermission() {
    try {
      host.startActivity(
          new Intent(
              Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
              Uri.parse("package:" + host.getPackageName())));
    } catch (ActivityNotFoundException | SecurityException unavailable) {
      ui.toast(host.getString(R.string.update_no_settings));
    }
  }

  private void install() {
    if (session.file == null
        || !session.file.isFile()
        || session.file.length() != session.release.size) {
      session.show(DOWNLOAD_ERROR);
      return;
    }
    if (!canInstall()) {
      session.show(PERMISSION);
      return;
    }
    // Leave an explicit retry action on return if the user cancels the system confirmation.
    session.show(INSTALL);
    try {
      Uri uri =
          UpdateProvider.getUriForFile(host, host.getPackageName() + ".updates", session.file);
      Intent intent =
          new Intent(Intent.ACTION_VIEW)
              .setDataAndType(uri, "application/vnd.android.package-archive")
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      host.startActivity(intent);
    } catch (RuntimeException unavailable) {
      session.show(INSTALL_ERROR);
    }
  }
}
