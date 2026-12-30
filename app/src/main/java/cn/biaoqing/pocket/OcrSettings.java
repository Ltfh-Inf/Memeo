package cn.biaoqing.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The provider belongs to the user. Switching modes does not discard it. */
final class OcrSettings {
  enum Mode {
    OFF(R.string.ocr_off, R.id.ocr_off),
    OFFLINE(R.string.ocr_offline, R.id.ocr_offline),
    ONLINE(R.string.ocr_online, R.id.ocr_online);
    final int label, id;

    Mode(int label, int id) {
      this.label = label;
      this.id = id;
    }
  }

  private final SharedPreferences prefs;

  interface KeySource {
    SecretKey get() throws Exception;
  }

  private final KeySource keys;

  OcrSettings(Context context) {
    this(context, OcrSettings::deviceKey);
  }

  OcrSettings(Context context, KeySource keys) {
    prefs = context.getSharedPreferences("photo_import", Context.MODE_PRIVATE);
    this.keys = keys;
  }

  Mode mode() {
    if (!prefs.getBoolean("recognize_text", true)) return Mode.OFF;
    return prefs.getBoolean("online_text", false) ? Mode.ONLINE : Mode.OFFLINE;
  }

  void setMode(Mode mode) {
    prefs
        .edit()
        .putBoolean("recognize_text", mode != Mode.OFF)
        .putBoolean("online_text", mode == Mode.ONLINE)
        .apply();
  }

  String address() {
    return prefs.getString("ocr_address", "");
  }

  String model() {
    return prefs.getString("ocr_model", "");
  }

  boolean configured() {
    return !address().isEmpty() && !model().isEmpty() && prefs.contains("ocr_token");
  }

  boolean online() {
    return mode() == Mode.ONLINE && configured();
  }

  private static final String BATCH_AUTO = "ocr_batch_auto";

  boolean automaticBatch() {
    return online() && prefs.getBoolean(BATCH_AUTO, false);
  }

  void setAutomaticBatch(boolean enabled) {
    prefs.edit().putBoolean(BATCH_AUTO, enabled).apply();
  }

  void clear() {
    prefs
        .edit()
        .remove(BATCH_AUTO)
        .remove("ocr_address")
        .remove("ocr_model")
        .remove("ocr_token")
        .apply();
  }

  static String endpoint(String address) {
    URI uri = URI.create(address.trim());
    if (!"https".equalsIgnoreCase(uri.getScheme())
        || uri.getHost() == null
        || uri.getRawUserInfo() != null
        || uri.getRawQuery() != null
        || uri.getRawFragment() != null
        || uri.getPort() == 0
        || uri.getPort() > 65535) throw new IllegalArgumentException();
    String path = uri.getRawPath().replaceFirst("/+$", "");
    if (path.isEmpty()) path = "/v1";
    if (!path.endsWith("/chat/completions")) path += "/chat/completions";
    return "https://" + uri.getRawAuthority().toLowerCase(Locale.ROOT) + path;
  }

  // Never send a previously saved secret to an edited endpoint.
  int validate(String address, String model, String key) {
    String url;
    try {
      url = endpoint(address);
    } catch (IllegalArgumentException invalid) {
      return R.string.api_invalid_url;
    }
    if (model.isEmpty() || model.length() > 256) return R.string.api_invalid_model;
    if (key.isEmpty()) {
      if (!configured() || !endpoint(address()).equals(url)) return R.string.api_need_key;
    } else if (!key.matches("[!-~]{1,4096}")) return R.string.api_need_key;
    return 0;
  }

  // Cryptographic operations and durable writes run only on workers.
  void save(String address, String model, String key) throws Exception {
    if (validate(address, model, key) != 0) throw new IllegalArgumentException();
    String url = endpoint(address);
    String token = prefs.getString("ocr_token", "");
    if (!key.isEmpty()) {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, keys.get());
      cipher.updateAAD(url.getBytes(StandardCharsets.UTF_8));
      token =
          Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)
              + "."
              + Base64.encodeToString(
                  cipher.doFinal(key.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
    }
    SharedPreferences.Editor edit = prefs.edit();
    if (!address.equals(address()) || !model.equals(model()) || !key.isEmpty())
      edit.remove(BATCH_AUTO);
    if (!edit.putString("ocr_address", address)
        .putString("ocr_model", model)
        .putString("ocr_token", token)
        .commit()) throw new java.io.IOException();
  }

  String keyFor(String url) throws Exception {
    if (!configured() || !endpoint(address()).equals(url)) throw new GeneralSecurityException();
    String[] data = prefs.getString("ocr_token", "").split("[.]");
    if (data.length != 2) throw new GeneralSecurityException();
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.DECRYPT_MODE,
        keys.get(),
        new GCMParameterSpec(128, Base64.decode(data[0], Base64.NO_WRAP)));
    cipher.updateAAD(url.getBytes(StandardCharsets.UTF_8));
    return new String(
        cipher.doFinal(Base64.decode(data[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
  }

  private static synchronized SecretKey deviceKey() throws Exception {
    String name = "memeo-ocr-api-v1";
    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    if (store.getKey(name, null) instanceof SecretKey key) return key;
    KeyGenerator generator =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    generator.init(
        new KeyGenParameterSpec.Builder(
                name, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
    return generator.generateKey();
  }
}
