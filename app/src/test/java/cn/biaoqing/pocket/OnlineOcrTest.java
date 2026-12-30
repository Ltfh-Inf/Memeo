package cn.biaoqing.pocket;

import static org.junit.Assert.*;

import android.content.Context;
import android.util.Base64;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public class OnlineOcrTest {
  static final String SERVICE = "https://vision.example/v1";
  static final String END = SERVICE + "/chat/completions";
  static final String KEY = "fake-test-key";
  private Pocket app;

  static OcrSettings testSettings(Pocket app) {
    javax.crypto.SecretKey key = new SecretKeySpec(new byte[32], "AES");
    return new OcrSettings(app, () -> key);
  }

  @Before
  public void setup() {
    app = Pocket.get(RuntimeEnvironment.getApplication());
    app.ocr = testSettings(app);
  }

  @After
  public void finish() {
    app.writes.shutdownNow();
    app.images.shutdownNow();
    app.reads.shutdownNow();
    app.catalog.close();
  }

  @Test
  public void batchConsentIsScopedToTheConfiguration() throws Exception {
    app.ocr.save(SERVICE, "vision", KEY);
    app.ocr.setMode(OcrSettings.Mode.ONLINE);
    assertFalse(app.ocr.automaticBatch());
    app.ocr.setAutomaticBatch(true);
    app.ocr.save(SERVICE, "vision", "");
    assertTrue(testSettings(app).automaticBatch());
    app.ocr.save(SERVICE, "different", "");
    assertFalse(app.ocr.automaticBatch());
    app.ocr.setAutomaticBatch(true);
    app.ocr.save(SERVICE, "different", "new-test-key");
    assertFalse(app.ocr.automaticBatch());
    app.ocr.setAutomaticBatch(true);
    app.ocr.save("https://other.example", "different", KEY);
    assertFalse(app.ocr.automaticBatch());
    app.ocr.setAutomaticBatch(true);
    app.ocr.clear();
    app.ocr.save(SERVICE, "vision", KEY);
    assertFalse(app.ocr.automaticBatch());
  }

  @Test
  public void legacyPreferenceAndSecretsStayLocal() throws Exception {
    var prefs = app.getSharedPreferences("photo_import", Context.MODE_PRIVATE);
    assertEquals(OcrSettings.Mode.OFFLINE, app.ocr.mode());
    prefs.edit().putBoolean("recognize_text", false).apply();
    assertEquals(OcrSettings.Mode.OFF, app.ocr.mode());
    app.ocr.setMode(OcrSettings.Mode.ONLINE);
    assertFalse(app.ocr.online());
    app.ocr.save(SERVICE, "vision", KEY);
    assertTrue(app.ocr.online());
    assertFalse(prefs.getAll().toString().contains(KEY));
    app.ocr.setMode(OcrSettings.Mode.OFF);
    app.ocr = testSettings(app);
    assertFalse(app.ocr.online());
    app.ocr.save(END, "vision2", "");
    assertEquals(KEY, app.ocr.keyFor(END));
    assertEquals("vision2", app.ocr.model());
    assertEquals(R.string.api_need_key, app.ocr.validate("https://another.example", "v", ""));
    assertThrows(
        Exception.class, () -> app.ocr.keyFor("https://another.example/v1/chat/completions"));
    prefs.edit().putString("ocr_address", "https://another.example").apply();
    assertThrows(
        Exception.class, () -> app.ocr.keyFor("https://another.example/v1/chat/completions"));
    app.ocr.clear();
    assertFalse(app.ocr.configured());
    assertFalse(prefs.contains("ocr_token"));
  }

  @Test
  public void onlyCleanHttpsEndpointsAreAccepted() {
    for (String input :
        new String[] {SERVICE, "https://vision.example", SERVICE + "/", END, END + "/"})
      assertEquals(END, OcrSettings.endpoint(input));
    assertEquals(
        "https://demo.example:8043/custom/path/chat/completions",
        OcrSettings.endpoint("https://demo.example:8043/custom/path/"));
    for (String input :
        new String[] {
          "http://example.org",
          "file:///tmp/x",
          "https://key@example.com",
          "https://example.com?key=a",
          "https://example.org#bad",
          "https://example.org:99999",
          "https:///malformed",
          "not a URL"
        }) assertEquals(R.string.api_invalid_url, app.ocr.validate(input, "v", KEY));
    assertEquals(R.string.api_need_key, app.ocr.validate(SERVICE, "v", "bad\r\nkey"));
    assertEquals(R.string.api_need_key, app.ocr.validate(SERVICE, "v", ""));
    assertEquals(R.string.api_invalid_model, app.ocr.validate(SERVICE, "", KEY));
  }

  private static String body(String text) throws Exception {
    return new JSONObject()
        .put(
            "choices",
            new JSONArray()
                .put(
                    new JSONObject()
                        .put("message", new JSONObject().put("content", text))
                        .put("finish_reason", "stop")))
        .toString();
  }

  @Test
  public void parsesPlainTextWithoutTrustingMalformedReplies() throws Exception {
    assertEquals("吃瓜\n猫猫！", OcrClient.text(body(" 吃瓜\n猫猫！\n")));
    assertEquals("", OcrClient.text(body("<NO_TEXT>")));
    assertThrows(
        IOException.class, () -> OcrClient.text(body("partial").replace("stop", "length")));
    assertThrows(IOException.class, () -> OcrClient.text(body("a".repeat(9000))));
    assertThrows(Exception.class, () -> OcrClient.text("{\"error\":\"no\"}"));
    assertThrows(Exception.class, () -> OcrClient.text("<html>"));
  }

  static class Connection extends HttpsURLConnection {
    final ByteArrayOutputStream sent = new ByteArrayOutputStream();
    int code = 200;
    boolean closed;
    String reply;

    Connection() throws Exception {
      super(new URL(END));
      reply = body("你好");
    }

    @Override
    public void disconnect() {
      closed = true;
    }

    @Override
    public boolean usingProxy() {
      return false;
    }

    @Override
    public void connect() {}

    @Override
    public String getCipherSuite() {
      return "";
    }

    @Override
    public Certificate[] getLocalCertificates() {
      return null;
    }

    @Override
    public Certificate[] getServerCertificates() {
      return null;
    }

    @Override
    public int getResponseCode() {
      return code;
    }

    @Override
    public OutputStream getOutputStream() {
      return sent;
    }

    @Override
    public InputStream getInputStream() {
      return new ByteArrayInputStream(reply.getBytes(StandardCharsets.UTF_8));
    }
  }

  @Test
  public void visionRequestHasOnlyThePromptAndImageAndDoesNotRedirect() throws Exception {
    app.ocr.save(SERVICE, "vision", KEY);
    byte[] jpeg = new byte[] {1, 2, 3};
    for (int status : new int[] {200, 302, 401, 429, 500}) {
      Connection c = new Connection();
      c.code = status;
      OcrClient client =
          new OcrClient(app) {
            @Override
            HttpsURLConnection open(URL url) {
              assertEquals(END, url.toString());
              return c;
            }
          };
      if (status == 200)
        assertEquals("你好", client.recognize(SERVICE, "vision", "", "image/jpeg", jpeg));
      else
        assertThrows(
            OcrClient.Failure.class,
            () -> client.recognize(SERVICE, "vision", "", "image/jpeg", jpeg));
      assertTrue(c.closed);
      assertFalse(c.getInstanceFollowRedirects());
      assertEquals("POST", c.getRequestMethod());
      assertEquals("Bearer " + KEY, c.getRequestProperty("Authorization"));
      String raw = c.sent.toString("UTF-8");
      assertFalse(raw.contains(KEY));
      JSONObject json = new JSONObject(raw);
      assertEquals("vision", json.getString("model"));
      assertFalse(json.getBoolean("stream"));
      assertEquals(1, json.getJSONArray("messages").length());
      JSONArray parts = json.getJSONArray("messages").getJSONObject(0).getJSONArray("content");
      assertEquals(2, parts.length());
      assertEquals("text", parts.getJSONObject(0).getString("type"));
      assertEquals(
          "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP),
          parts.getJSONObject(1).getJSONObject("image_url").getString("url"));
    }
  }
}
