package cn.biaoqing.pocket;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.biaoqing.pocket.Ui.*;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** All information pages work offline. Only an explicit update check initiates a request. */
public final class InfoActivity extends Screen {
  enum Page {
    ABOUT(R.string.about),
    DISCLAIMER(R.string.disclaimer),
    LICENSE(R.string.project_license),
    THIRD_PARTY(R.string.third_party);
    final int title;

    Page(int title) {
      this.title = title;
    }
  }

  private static final String PAGE = "cn.biaoqing.pocket.info.PAGE";

  static void open(Context c, Page page) {
    c.startActivity(new Intent(c, InfoActivity.class).putExtra(PAGE, page.name()));
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    Page page;
    try {
      String name = getIntent().getStringExtra(PAGE);
      page = name == null ? Page.ABOUT : Page.valueOf(name);
    } catch (IllegalArgumentException invalid) {
      finish();
      return;
    }
    setTitle(page.title);
    LinearLayout root = ui.box(true);
    root.addView(ui.pageHeading(this, page.title, R.id.info_back));
    ScrollView scroll = new ScrollView(this);
    scroll.setId(R.id.info_scroll);
    LinearLayout content = ui.box(true);
    ui.gap(content, 16);
    switch (page) {
      case ABOUT -> about(content);
      case DISCLAIMER -> disclaimer(content);
      case LICENSE -> license(content, false);
      case THIRD_PARTY -> license(content, true);
    }
    ui.gap(content, 22);
    scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);
    ui.weight(root, scroll);
    ui.root(this, root);
  }

  private UpdateSession updates;
  private UpdatePrompt prompt;

  @Override
  public Object onRetainNonConfigurationInstance() {
    return updates;
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (prompt != null) prompt.resume();
  }

  @Override
  protected void onPause() {
    if (prompt != null) prompt.pause();
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    if (prompt != null) prompt.destroy();
    super.onDestroy();
  }

  private LinearLayout card(LinearLayout parent) {
    LinearLayout block = ui.box(true);
    block.setBackground(ui.round(WHITE, 20));
    block.setPadding(ui.dp(19), ui.dp(20), ui.dp(19), ui.dp(20));
    ui.block(parent, block, WRAP_CONTENT);
    return block;
  }

  private TextView paragraph(String text) {
    TextView body = ui.text(text, 15, 0xff555269, false);
    body.setLineSpacing(ui.dp(5), 1);
    return body;
  }

  private void about(LinearLayout content) {
    LinearLayout overview = card(content);
    LinearLayout identity = ui.box(false);
    identity.addView(ui.logo(R.drawable.ic_meme_header), ui.dp(72), ui.dp(72));
    ui.gap(identity, 16);
    LinearLayout name = ui.box(true);
    name.addView(ui.text(getString(R.string.app_name), 27, INK, true));
    ui.gap(name, 5);
    name.addView(
        ui.text(getString(R.string.version_label, BuildConfig.VERSION_NAME), 14, MUTED, false));
    ui.fill(identity, name, WRAP_CONTENT);
    overview.addView(identity);
    ui.gap(overview, 18);
    overview.addView(paragraph(getString(R.string.about_intro)));
    ui.gap(overview, 18);
    View rule = new View(this);
    rule.setBackgroundColor(SOFT);
    ui.block(overview, rule, ui.dp(1));
    ui.gap(overview, 15);
    LinearLayout developer = ui.box(false);
    ui.fill(developer, ui.text(getString(R.string.developer), 15, MUTED, false), WRAP_CONTENT);
    developer.addView(ui.text(getString(R.string.developer_name), 15, INK, true));
    overview.addView(developer);
    ui.gap(content, 24);
    TextView heading = ui.text(getString(R.string.about_more), 14, MUTED, true);
    heading.setPaddingRelative(ui.dp(6), 0, 0, 0);
    content.addView(heading);
    ui.gap(content, 10);
    LinearLayout links = ui.navGroup();
    updates =
        getLastNonConfigurationInstance() instanceof UpdateSession retained
            ? retained
            : new UpdateSession(pocket.newUpdateClient);
    prompt = new UpdatePrompt(this, updates);
    ui.navLink(
        links, R.id.info_update, R.string.update_check, R.drawable.ic_info_update, updates::check);
    ui.navLink(
        links,
        R.id.info_project,
        R.string.project_home,
        R.drawable.ic_info_project,
        R.drawable.ic_info_external,
        this::openProject);
    ui.navLink(links, R.id.info_help, R.string.help, R.drawable.ic_import_ask, this::instructions);
    licenseLink(links);
    ui.navLink(
        links,
        R.id.info_third_party,
        R.string.third_party,
        R.drawable.ic_info_third,
        () -> open(this, Page.THIRD_PARTY));
    ui.block(content, links, WRAP_CONTENT);
  }

  private void openProject() {
    try {
      startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(MemeoRelease.PROJECT)));
    } catch (ActivityNotFoundException | SecurityException unavailable) {
      ui.toast(getString(R.string.update_no_browser));
    }
  }

  private void licenseLink(LinearLayout links) {
    ui.navLink(
        links,
        R.id.info_license,
        R.string.project_license,
        R.drawable.ic_info_license,
        () -> open(this, Page.LICENSE));
  }

  private void section(LinearLayout body, int heading, int text) {
    if (body.getChildCount() > 0) ui.gap(body, 20);
    body.addView(ui.text(getString(heading), 16, INK, true));
    ui.gap(body, 6);
    body.addView(paragraph(getString(text)));
  }

  private void disclaimer(LinearLayout content) {
    LinearLayout body = card(content);
    section(body, R.string.notice_images, R.string.notice_images_body);
    section(body, R.string.notice_use, R.string.notice_use_body);
    section(body, R.string.notice_storage, R.string.notice_storage_body);
    section(body, R.string.notice_data, R.string.notice_data_body);
    section(body, R.string.ocr_title, R.string.ocr_privacy);
    section(body, R.string.update_check, R.string.update_privacy);
    section(body, R.string.notice_send, R.string.notice_send_body);
    section(body, R.string.notice_warranty, R.string.notice_warranty_body);
    ui.gap(content, 14);
    LinearLayout links = ui.navGroup();
    licenseLink(links);
    ui.block(content, links, WRAP_CONTENT);
  }

  private void license(LinearLayout content, boolean thirdParty) {
    LinearLayout intro = card(content);
    intro.addView(
        paragraph(getString(thirdParty ? R.string.third_party_note : R.string.license_note)));
    if (thirdParty) {
      for (String group : readText(R.raw.runtime_components).split("\n\n")) {
        String[] lines = group.split("\n", 2);
        ui.gap(intro, 20);
        intro.addView(ui.text(lines[0], 16, INK, true));
        ui.gap(intro, 6);
        intro.addView(ui.text(lines[1], 14, 0xff555269, false));
      }
    }
    ui.gap(content, 14);
    LinearLayout document = card(content);
    document.addView(ui.text(getString(R.string.license_text), 16, INK, true));
    ui.gap(document, 12);
    TextView text =
        ui.text(
            thirdParty
                ? readText(R.raw.onnx_license) + "\n\n" + licenseText(R.raw.apache_license)
                : licenseText(R.raw.memeo_license),
            14,
            INK,
            false);
    text.setLineSpacing(ui.dp(3), 1);
    text.setId(R.id.info_text);
    text.setTextIsSelectable(true);
    document.addView(text);
  }

  // Let the phone wrap license prose. Keep the header, paragraphs and list items separate.
  private String licenseText(int file) {
    String[] paragraphs = readText(file).replaceAll("(?m)^ +", "").split("\n\n");
    for (int i = 1; i < paragraphs.length; i++) {
      paragraphs[i] = paragraphs[i].replaceAll("\n(?!\\([a-z]+\\) )", " ");
    }
    return String.join("\n\n", paragraphs);
  }

  private String readText(int file) {
    try (BufferedReader reader =
        new BufferedReader(
            new InputStreamReader(getResources().openRawResource(file), StandardCharsets.UTF_8))) {
      StringBuilder result = new StringBuilder();
      String line;
      while ((line = reader.readLine()) != null) result.append(line).append('\n');
      return result.toString().trim();
    } catch (IOException error) {
      throw new IllegalStateException("Cannot read bundled license", error);
    }
  }
}
