package cn.biaoqing.pocket;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;

/** A non-focusable callout in the picker's own window, anchored to one thumbnail. */
final class StickerPreview extends FrameLayout {
  private final Ui ui;
  private final ImageView picture;
  private final Paint paper = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path outline = new Path();

  StickerPreview(Context context) {
    super(context);
    ui = new Ui(context);
    setWillNotDraw(false);
    paper.setColor(Color.WHITE);
    paper.setShadowLayer(ui.dp(7), 0, ui.dp(2), 0x42201b36);
    line.setStyle(Paint.Style.STROKE);
    line.setColor(0x22201b36);
    line.setStrokeWidth(1);
    picture = new ImageView(context);
    picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
    picture.setBackground(ui.round(Color.WHITE, 9));
    picture.setClipToOutline(true);
    addView(picture);
    setVisibility(GONE);
  }

  void show(ImageView source, Sticker item, Rect room) {
    View parent = (View) getParent();
    int[] root = new int[2], loc = new int[2];
    parent.getLocationOnScreen(root);
    source.getLocationOnScreen(loc);
    int center = loc[0] - root[0] + source.getWidth() / 2;
    int top = loc[1] - root[1], bottom = top + source.getHeight();
    if (room.isEmpty() || top >= room.bottom || bottom <= room.top) {
      hide();
      return;
    }
    int shadow = ui.dp(10), padding = ui.dp(8), tail = ui.dp(8), gap = ui.dp(3);
    int aboveSpace = top - room.top - gap, belowSpace = room.bottom - bottom - gap;
    int target = Math.min(ui.dp(208), room.width() - 2 * shadow);
    boolean above = aboveSpace >= Math.min(target, ui.dp(172)) + tail || aboveSpace >= belowSpace;
    int space = (above ? aboveSpace : belowSpace) - tail;
    int side = Math.max(1, Math.min(space, target) - 2 * padding);
    Drawable thumb = source.getDrawable();
    float ratio = thumb.getIntrinsicWidth() / (float) Math.max(1, thumb.getIntrinsicHeight());
    int w = Math.round(side * Math.max(.6f, Math.min(1f, ratio)));
    int h = Math.round(side * Math.max(.6f, Math.min(1f, 1f / ratio)));
    int cardWidth = w + 2 * padding, cardHeight = h + 2 * padding;
    int left = Math.max(room.left, Math.min(center - cardWidth / 2, room.right - cardWidth));
    int y = above ? top - gap - tail - cardHeight : bottom + gap + tail;
    int xTip = shadow + Math.max(ui.dp(20), Math.min(cardWidth - ui.dp(20), center - left));
    int cardY = shadow + (above ? 0 : tail);
    int edge = cardY + (above ? cardHeight : 0);
    outline.reset();
    outline.addRoundRect(
        shadow,
        cardY,
        shadow + cardWidth,
        cardY + cardHeight,
        ui.dp(15),
        ui.dp(15),
        Path.Direction.CW);
    Path pointer = new Path();
    pointer.moveTo(xTip - tail - 1, edge + (above ? -1 : 1));
    pointer.lineTo(xTip, edge + (above ? tail : -tail));
    pointer.lineTo(xTip + tail + 1, edge + (above ? -1 : 1));
    pointer.close();
    outline.op(pointer, Path.Op.UNION);

    // Coordinates were measured from the physical left edge, also in RTL layouts.
    int gravity =
        Gravity.TOP
            | (parent.getLayoutDirection() == LAYOUT_DIRECTION_RTL ? Gravity.END : Gravity.START);
    LayoutParams bounds =
        new LayoutParams(cardWidth + 2 * shadow, cardHeight + 2 * shadow + tail, gravity);
    bounds.leftMargin = left - shadow;
    bounds.topMargin = y - shadow - (above ? 0 : tail);
    setLayoutParams(bounds);
    LayoutParams image = new LayoutParams(w, h, gravity);
    image.leftMargin = shadow + padding;
    image.topMargin = cardY + padding;
    picture.setLayoutParams(image);
    picture.setContentDescription(item.tags.isEmpty() ? item.description : item.tags);
    Pictures.show(picture, null, item.uri, Math.max(w, h), true);
    // The thumbnail is available on the first frame, even if decoding the animation takes longer.
    if (thumb instanceof BitmapDrawable)
      picture.setImageBitmap(((BitmapDrawable) thumb).getBitmap());
    setVisibility(VISIBLE);
    invalidate();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    canvas.drawPath(outline, paper);
    canvas.drawPath(outline, line);
  }

  void hide() {
    setVisibility(GONE);
    Pictures.stop(picture);
  }

  @Override
  protected void onDetachedFromWindow() {
    Pictures.stop(picture);
    super.onDetachedFromWindow();
  }
}
