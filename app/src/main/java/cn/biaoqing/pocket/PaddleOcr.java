package cn.biaoqing.pocket;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.os.SystemClock;
import cn.biaoqing.pocket.OutlinedText.Reading;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeoutException;

/** Local CPU inference. Each import queue reuses two sessions, one image at a time. */
final class PaddleOcr implements AutoCloseable {
  static final int SIDE = 960;
  private static final int LINE_HEIGHT = 48;
  private static final int MAX_LINE_WIDTH = 1280;
  private static final int MAX_LINES = 96;
  private static final Paint FILTER = new Paint(Paint.FILTER_BITMAP_FLAG);
  private static final float[][] DET_NORMALIZE = normalization();
  private final OrtEnvironment env;
  private final OrtSession detector, recognizer;
  private final String[] labels;
  private FloatBuffer buffer;
  private int[] pixels;

  PaddleOcr(AssetManager assets) throws IOException, OrtException {
    env = OrtEnvironment.getEnvironment();
    env.setTelemetry(false);
    labels = readLabels(assets);
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
      opts.setIntraOpNumThreads(2);
      opts.setInterOpNumThreads(1);
      opts.addConfigEntry("session.intra_op.allow_spinning", "0");
      opts.setMemoryPatternOptimization(false);
      opts.setCPUArenaAllocator(false);
      detector = load(assets, "ocr/det-v6-tiny.onnx", opts);
      try {
        recognizer = load(assets, "ocr/rec-v4.onnx", opts);
      } catch (IOException | OrtException | RuntimeException | Error failure) {
        detector.close();
        throw failure;
      }
    }
  }

  private OrtSession load(AssetManager assets, String name, OrtSession.SessionOptions opts)
      throws IOException, OrtException {
    // AssetInputStream.available() returns the remaining uncompressed length.
    try (DataInputStream in =
        new DataInputStream(assets.open(name, AssetManager.ACCESS_STREAMING))) {
      byte[] model = new byte[in.available()];
      in.readFully(model);
      return env.createSession(model, opts);
    }
  }

  static String[] readLabels(AssetManager assets) throws IOException {
    List<String> chars = new ArrayList<>();
    chars.add(""); // CTC blank
    try (BufferedReader in =
        new BufferedReader(
            new InputStreamReader(assets.open("ocr/keys.txt"), StandardCharsets.UTF_8))) {
      String line;
      while ((line = in.readLine()) != null) chars.add(line);
    }
    chars.add(" ");
    if (chars.size() != 6625) throw new IOException("Unexpected text dictionary size");
    return chars.toArray(new String[0]);
  }

  Reading recognize(Bitmap bitmap, long deadline) throws OrtException, TimeoutException {
    int w = bitmap.getWidth(), h = bitmap.getHeight();
    double ratio = Math.min(2.0, SIDE / (double) Math.max(w, h));
    int dw = aligned(w * ratio), dh = aligned(h * ratio);
    Bitmap resized = Bitmap.createScaledBitmap(bitmap, dw, dh, true);
    FloatBuffer map;
    try {
      map = infer(detector, resized, dw, true);
    } finally {
      if (resized != bitmap) resized.recycle();
    }
    List<TextRegions.Line> lines = new TextRegions(dw, dh).find(map, w, h);
    Caption caption = new Caption();
    for (int i = 0; i < Math.min(MAX_LINES, lines.size()); i++) {
      if (SystemClock.elapsedRealtime() >= deadline || Thread.currentThread().isInterrupted()) {
        Reading partial = caption.result();
        if (partial.letters == 0) throw new TimeoutException();
        return partial;
      }
      TextRegions.Line box = lines.get(i);
      caption.add(line(bitmap, box), box.detectionScore);
    }
    return caption.result();
  }

  /**
   * Score entire lines normally. An isolated glyph needs support from both models: a recognizer can
   * be quite sure of a letter even when looking at artwork.
   */
  static final class Caption {
    private final StringBuilder text = new StringBuilder();
    private float total;
    private int length;
    private Reading single;
    private int plausibleSingles;

    void add(Reading r, float detection) {
      if (r.letters == 0 || r.confidence < .5f) return;
      if (r.letters == 1 && (detection < .85f || r.confidence < .80f)) {
        // Defer the softer single-character rule until we know there is no other caption.
        if (detection >= .75f && r.confidence >= .60f) {
          single = r;
          plausibleSingles++;
        }
        return;
      }
      if (text.length() > 0) text.append('\n');
      text.append(r.text);
      length += r.letters;
      total += r.letters * r.confidence;
    }

    Reading result() {
      if (length == 0 && plausibleSingles == 1) return single;
      return new Reading(text.toString(), length == 0 ? 0 : total / length);
    }
  }

  private static int aligned(double size) {
    return 32 * Math.max(1, (int) Math.round(size / 32));
  }

  private Reading line(Bitmap bitmap, TextRegions.Line box) throws OrtException {
    int width =
        Math.min(
            MAX_LINE_WIDTH,
            Math.max(
                1, (int) Math.ceil(LINE_HEIGHT * (int) box.width / (double) (int) box.height)));
    Matrix projection = new Matrix();
    float[] target = {0, 0, width, 0, width, LINE_HEIGHT, 0, LINE_HEIGHT};
    if (!projection.setPolyToPoly(box.corners, 0, target, 0, 4)) return new Reading("", 0);
    Bitmap strip = Bitmap.createBitmap(width, LINE_HEIGHT, Bitmap.Config.ARGB_8888);
    try {
      Canvas canvas = new Canvas(strip);
      canvas.drawColor(Color.WHITE);
      canvas.drawBitmap(bitmap, projection, FILTER);
      // The recognition model expects zero padding to at least 320 columns after normalization.
      return decode(infer(recognizer, strip, Math.max(width, 320), false), labels);
    } finally {
      strip.recycle();
    }
  }

  private static float[][] normalization() {
    float[][] values = new float[3][256];
    for (int i = 0; i < 256; i++) {
      values[0][i] = (i / 255f - .485f) / .229f;
      values[1][i] = (i / 255f - .456f) / .224f;
      values[2][i] = (i / 255f - .406f) / .225f;
    }
    return values;
  }

  private FloatBuffer infer(OrtSession session, Bitmap source, int width, boolean detection)
      throws OrtException {
    int height = source.getHeight(), used = source.getWidth(), plane = height * width;
    if (pixels == null || pixels.length < used * height) pixels = new int[used * height];
    source.getPixels(pixels, 0, used, 0, 0, used, height);
    if (buffer == null || buffer.capacity() < 3 * plane)
      buffer =
          ByteBuffer.allocateDirect(3 * plane * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    buffer.clear();
    buffer.limit(plane * 3);
    // Both exports use planar BGR, but the two training pipelines use different scales.
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        int i = y * width + x;
        if (x >= used) {
          buffer.put(i, 0f);
          buffer.put(i + plane, 0f);
          buffer.put(i + 2 * plane, 0f);
          continue;
        }
        int c = pixels[y * used + x];
        int b = c & 255, g = (c >>> 8) & 255, r = (c >>> 16) & 255;
        if (detection) {
          buffer.put(i, DET_NORMALIZE[0][b]);
          buffer.put(i + plane, DET_NORMALIZE[1][g]);
          buffer.put(i + 2 * plane, DET_NORMALIZE[2][r]);
        } else {
          buffer.put(i, b / 127.5f - 1f);
          buffer.put(i + plane, g / 127.5f - 1f);
          buffer.put(i + 2 * plane, r / 127.5f - 1f);
        }
      }
    }
    String inputName = session.getInputNames().iterator().next();
    try (OnnxTensor input = OnnxTensor.createTensor(env, buffer, new long[] {1, 3, height, width});
        OrtSession.Result result = session.run(Collections.singletonMap(inputName, input))) {
      OnnxTensor output = (OnnxTensor) result.get(0);
      long[] shape = output.getInfo().getShape();
      if (!detection && shape[shape.length - 1] != labels.length)
        throw new IllegalStateException("Unexpected recognizer vocabulary");
      // getFloatBuffer returns a copy, valid after the native result is closed.
      return output.getFloatBuffer();
    }
  }

  // Greedy CTC, with a blank separating legitimate repeated characters.
  static Reading decode(FloatBuffer probs, String[] labels) {
    if (probs.remaining() % labels.length != 0)
      throw new IllegalArgumentException("Malformed CTC output");
    StringBuilder text = new StringBuilder();
    float sum = 0;
    int count = 0, last = 0;
    while (probs.hasRemaining()) {
      int index = 0;
      float best = probs.get();
      for (int k = 1; k < labels.length; k++) {
        float p = probs.get();
        if (p > best) {
          index = k;
          best = p;
        }
      }
      if (index != 0 && index != last) {
        text.append(labels[index]);
        sum += best;
        count++;
      }
      last = index;
    }
    return new Reading(text.toString().trim(), count == 0 ? 0 : sum / count);
  }

  @Override
  public void close() {
    closeSession(detector);
    closeSession(recognizer);
    pixels = null;
    buffer = null;
  }

  private static void closeSession(OrtSession session) {
    try {
      session.close();
    } catch (OrtException ignored) {
      /* No further inference is queued. */
    }
  }
}
