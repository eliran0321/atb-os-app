package il.co.all4fun.atb;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import androidx.core.graphics.Insets;

/**
 * The first seconds of the app. The web view starts empty, and until the first page of the
 * system arrives the app would be a blank ink screen. The curtain covers that time: the logo
 * starts exactly where the launch screen of the phone drew it and rises, the elephant of ATB
 * comes up under it, and a bowling ball rolls by for as long as the page takes.
 *
 * It is the opening page of the system (/start) without its two tiles, measured the way the
 * page measures itself, so for someone who is not signed in the tiles simply appear under the
 * elephant. Someone who is signed in goes from it to the home screen. The same curtain as in
 * the iPhone app (LaunchCurtain in SceneDelegate.swift): the numbers here are its numbers.
 *
 * Everything is drawn from the time that has passed since the first frame, so there is one
 * clock and nothing to keep in step.
 */
final class LaunchCurtain extends View {

    /** How wide the phone's own launch screen draws the logo, in dp (drawable/splash_logo.xml). */
    private static final float LAUNCH_LOGO_WIDTH = 150f;
    /** The logo picture is 1816 by 1159, the elephant 720 by 841. */
    private static final float LOGO_RATIO = 1816f / 1159f;
    private static final float ELEPHANT_RATIO = 841f / 720f;

    /**
     * The faint balls at the edges of the opening page: the middle in percent of the page, the
     * size in percent of the short side of the screen, and the turn of the holes in degrees.
     */
    private static final float[][] EDGE_BALLS = { { -5, 31, 36, 20 }, { 103, 15, 24, 140 }, { 99, 60, 13, 260 } };
    private static final float EDGE_BALL_OPACITY = 0.13f;

    private static final int SHADE = Color.rgb(10, 4, 20);

    // The curve of the opening page (start-rise), and the two stock curves of the iPhone.
    private static final Interpolator RISE = new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    private static final Interpolator EASE_OUT = new PathInterpolator(0f, 0f, 0.58f, 1f);
    private static final Interpolator EASE_IN_OUT = new PathInterpolator(0.42f, 0f, 0.58f, 1f);
    private static final Interpolator ROLL = new PathInterpolator(0.45f, 0.05f, 0.55f, 0.95f);

    /** One pass of the ball from right to left, and the wait out of sight after it, in seconds. */
    private static final float PASS = 1.7f;
    private static final float PASS_REST = 0.6f;

    private final float dp;
    private final Bitmap logo;
    private final Bitmap elephant;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final int[] place = new int[2];

    /** With the animations of the phone turned off, things come in and then stand still. */
    private final boolean still;
    /** Seconds to hold the first frame, to look at it (MainActivity passes it in a test build). */
    private final float wait;

    /** How far the page that follows keeps its content from the edges of the screen, in px. */
    private Insets safe = Insets.NONE;
    private long since = -1;

    // Where everything is, in px. Filled by measure().
    private boolean low;
    private float logoX;
    private float logoY;
    private float logoWidth;
    private float logoHeight;
    private float elephantX;
    private float elephantFoot;
    private float elephantWidth;
    private float elephantHeight;
    private float lightX;
    private float lightY;
    private float lightRadius;
    private float glowUnit;
    private float rollerSize;
    private float rollerY;

    // What depends on the sizes, built once for each size.
    private Shader lightShade;
    private Shader glowTop;
    private Shader glowBottom;
    private Shader rollerBody;
    private final Bitmap[] edgeBalls = new Bitmap[EDGE_BALLS.length];
    private Bitmap elephantShadow;
    private float shadowScale;
    private final int[] shadowShift = new int[2];

    LaunchCurtain(Context context, float waitSeconds) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        logo = BitmapFactory.decodeResource(getResources(), R.drawable.launch_logo);
        elephant = BitmapFactory.decodeResource(getResources(), R.drawable.launch_elephant);
        still = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled();
        wait = Math.max(0f, waitSeconds);
        setBackgroundColor(MainActivity.INK);
        // Nothing under the curtain is touched while it is up.
        setClickable(true);
    }

    /** The edges that the page under the curtain keeps clear: it pads itself by the same. */
    void setSafe(Insets insets) {
        if (insets.equals(safe)) return;
        safe = insets;
        measure();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        measure();
    }

    /**
     * The numbers are the numbers of the opening page (src/app/start/page.tsx in the system),
     * measured the way the web view measures them: its "px" are dp here, "vw" and "vh" are the
     * whole view, and one "rem" is 15 on a phone and 16 on anything wider (globals.css). The
     * page takes the whole view; its lights and its faint balls go from edge to edge, and its
     * content is padded away from the safe edges.
     */
    private void measure() {
        float width = getWidth() / dp;
        float height = getHeight() / dp;
        if (width <= 0 || height <= 0) return;
        float pageLeft = safe.left / dp;
        float pageTop = safe.top / dp;
        float pageWidth = width - pageLeft - safe.right / dp;
        float pageBottom = height - safe.bottom / dp;
        float pageHeight = pageBottom - pageTop;
        float middle = pageLeft + pageWidth / 2;
        // A wide screen has everything together in the middle; a tablet standing up has the
        // layout of a phone with larger pieces.
        boolean wide = pageWidth >= 1024;
        boolean tablet = pageWidth >= 640 && !wide;
        float rem = pageWidth < 640 ? 15 : 16;
        // A phone on its side has no room for the elephant.
        low = height <= 520;

        float top = Math.max(2 * rem, 0.06f * height);
        float foot = 1.75f * rem;
        // A tile is as tall as what is in it: the badge, the word (28), the gaps.
        float tiles = tablet ? Math.max(11 * rem, 9.5f * rem + 28) : Math.max(9 * rem, 7.75f * rem + 28);
        // How far the elephant sits into the tiles.
        float sink = (tablet ? 2.5f : 2f) * rem;
        float elephantW = low ? 0
            : tablet ? min(0.58f * width, 0.40f * height, 28 * rem) : min(0.76f * width, 0.38f * height, 21 * rem);
        float elephantH = elephantW * ELEPHANT_RATIO;
        float elephantRoom = Math.max(0, elephantH - sink);
        float logoH = tablet
            ? Math.min(Math.max(7 * rem, 0.16f * height), 12 * rem)
            : Math.min(Math.max(5.5f * rem, 0.17f * height), 9 * rem);
        float light = tablet ? min(0.96f * width, 0.58f * height, 44 * rem) : min(1.08f * width, 0.54f * height, 30 * rem);

        float tilesTop;
        float logoMiddle;
        if (wide) {
            float gap = 3 * rem;
            float block = logoH + gap + elephantRoom + tiles;
            float blockTop = pageTop + top + (pageHeight - top - foot - block) / 2;
            logoMiddle = blockTop + logoH / 2;
            tilesTop = blockTop + logoH + gap + elephantRoom;
        } else {
            tilesTop = pageBottom - foot - tiles;
            logoMiddle = (pageTop + top + tilesTop - elephantRoom) / 2;
        }

        logoHeight = logoH * dp;
        logoWidth = logoHeight * LOGO_RATIO;
        logoX = middle * dp;
        logoY = logoMiddle * dp;
        elephantWidth = elephantW * dp;
        elephantHeight = elephantH * dp;
        elephantX = middle * dp;
        elephantFoot = (tilesTop + sink) * dp;
        lightRadius = light / 2 * dp;
        lightX = middle * dp;
        lightY = (tilesTop - 0.06f * elephantRoom) * dp - lightRadius;
        glowUnit = rem * dp;
        // The ball rolls where the two tiles of the page will be.
        rollerSize = (pageWidth < 640 ? 48 : 64) * dp;
        rollerY = (tilesTop + tiles / 2) * dp;

        build(Math.min(width, height) * dp);
    }

    private static float min(float a, float b, float c) {
        return Math.min(a, Math.min(b, c));
    }

    private static int tint(int red, int green, int blue, float alpha) {
        return Color.argb(Math.round(alpha * 255), red, green, blue);
    }

    /** A light that fades from its middle: the colors run from the middle to the given radius. */
    private static Shader light(float radius, int[] colors, float[] stops) {
        return new RadialGradient(0, 0, radius, colors, stops, Shader.TileMode.CLAMP);
    }

    private void build(float shortSide) {
        lightShade = light(
            Math.max(1, lightRadius),
            new int[] { tint(196, 181, 253, 0.5f), tint(139, 92, 246, 0.42f), tint(109, 40, 217, 0.16f), tint(109, 40, 217, 0) },
            new float[] { 0, 0.38f, 0.68f, 1 }
        );
        // The two purple lights in the corners of the page: ovals, drawn as squeezed circles.
        glowTop = light(34 * glowUnit, new int[] { tint(139, 92, 246, 0.42f), tint(139, 92, 246, 0) }, new float[] { 0, 0.7f });
        glowBottom = light(30 * glowUnit, new int[] { tint(124, 58, 237, 0.38f), tint(124, 58, 237, 0) }, new float[] { 0, 0.7f });
        rollerBody = bodyShade(rollerSize / 100);

        // A faint ball is one picture at one opacity (its holes do not show through its body),
        // so each is drawn once here and only placed afterwards.
        for (int i = 0; i < EDGE_BALLS.length; i++) {
            int size = Math.max(1, Math.round(EDGE_BALLS[i][2] / 100 * shortSide));
            Bitmap picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            ball(new Canvas(picture), size, bodyShade(size / 100f), (float) Math.toRadians(EDGE_BALLS[i][3]), false);
            edgeBalls[i] = picture;
        }

        // The shadow under the elephant: its outline, blurred. Made small and stretched back,
        // a blur shows no difference and the phone has four times less to do.
        elephantShadow = null;
        if (elephantWidth >= 8) {
            shadowScale = 4;
            Bitmap small = Bitmap.createScaledBitmap(
                elephant,
                Math.max(1, Math.round(elephantWidth / shadowScale)),
                Math.max(1, Math.round(elephantHeight / shadowScale)),
                true
            );
            Paint blur = new Paint();
            blur.setMaskFilter(new BlurMaskFilter(Math.max(1, 9 * dp / shadowScale), BlurMaskFilter.Blur.NORMAL));
            elephantShadow = small.extractAlpha(blur, shadowShift);
        }
    }

    /**
     * The body of the bowling ball of the system (clock/bowling-balls.tsx): glossy purple, lit
     * from the upper left. For a ball drawn from its own corner, `unit` being a hundredth of it.
     */
    private static Shader bodyShade(float unit) {
        return new RadialGradient(
            34.64f * unit,
            28.88f * unit,
            Math.max(1, 74.88f * unit),
            new int[] { Color.rgb(237, 233, 254), Color.rgb(167, 139, 250), Color.rgb(124, 58, 237), Color.rgb(59, 7, 100) },
            new float[] { 0, 0.3f, 0.7f, 1 },
            Shader.TileMode.CLAMP
        );
    }

    /**
     * The ball on a 100 by 100 square from the corner of the canvas: the body is a circle of
     * radius 48, the holes are at (41, 32), (59, 32) and (50, 50), the shine at (32, 24). The
     * holes turn on their own, so that the shine stays on top while the ball rolls.
     */
    private void ball(Canvas canvas, float size, Shader body, float turn, boolean grounded) {
        float unit = size / 100;
        paint.setAlpha(255);
        paint.setShader(body);
        if (grounded) paint.setShadowLayer(7 * dp, 0, 6 * dp, tint(10, 4, 20, 0.5f));
        canvas.drawCircle(50 * unit, 50 * unit, 48 * unit, paint);
        paint.clearShadowLayer();
        paint.setShader(null);

        paint.setColor(MainActivity.INK);
        canvas.save();
        canvas.rotate((float) Math.toDegrees(turn), 50 * unit, 50 * unit);
        canvas.drawCircle(41 * unit, 32 * unit, 5.5f * unit, paint);
        canvas.drawCircle(59 * unit, 32 * unit, 5.5f * unit, paint);
        canvas.drawCircle(50 * unit, 50 * unit, 6.8f * unit, paint);
        canvas.restore();

        paint.setColor(tint(255, 255, 255, 0.4f));
        canvas.save();
        canvas.rotate(-32, 32 * unit, 24 * unit);
        box.set(19 * unit, 17 * unit, 45 * unit, 31 * unit);
        canvas.drawOval(box, paint);
        canvas.restore();
        paint.setColor(Color.BLACK);
    }

    /** How far along something is: 0 before it begins, 1 after it ends, eased in between. */
    private static float part(float time, float begin, float length, Interpolator curve) {
        float done = (time - begin) / length;
        if (done <= 0) return 0;
        if (done >= 1) return 1;
        return curve.getInterpolation(done);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0 || lightShade == null) return;
        long now = SystemClock.uptimeMillis();
        if (since < 0) since = now;
        // Seconds since the opening began. Negative while the first frame is held.
        float time = (now - since) / 1000f - wait;

        // What the page draws behind everything: its two lights and its faint balls, fading in.
        float behind = part(time, 0.1f, 0.7f, EASE_OUT);
        if (behind > 0) {
            int alpha = Math.round(behind * 255);
            oval(canvas, width, 0, 34 * glowUnit, 26 * glowUnit, glowTop, alpha);
            oval(canvas, 0, height, 30 * glowUnit, 24 * glowUnit, glowBottom, alpha);
            paint.setAlpha(Math.round(behind * EDGE_BALL_OPACITY * 255));
            for (int i = 0; i < EDGE_BALLS.length; i++) {
                Bitmap picture = edgeBalls[i];
                canvas.drawBitmap(
                    picture,
                    EDGE_BALLS[i][0] / 100 * width - picture.getWidth() / 2f,
                    EDGE_BALLS[i][1] / 100 * height - picture.getHeight() / 2f,
                    paint
                );
            }
            paint.setAlpha(255);
        }

        // The elephant and the light behind it come up together, and then it breathes from its
        // feet, which stay on the ground: 4.5 seconds for a breath in and out (start-breathe).
        float stage = part(time, 0.26f, 0.56f, RISE);
        if (stage > 0 && !low) {
            canvas.save();
            canvas.translate(0, 14 * dp * (1 - stage));
            float grow = 0.97f + 0.03f * stage;
            canvas.scale(grow, grow, width / 2f, height / 2f);
            int alpha = Math.round(stage * 255);

            canvas.save();
            canvas.translate(lightX, lightY);
            paint.setShader(lightShade);
            paint.setAlpha(alpha);
            canvas.drawCircle(0, 0, lightRadius, paint);
            paint.setShader(null);
            canvas.restore();

            float breath = 1;
            if (!still && time > 0.9f) {
                float beat = ((time - 0.9f) / 2.25f) % 2;
                breath = 1 + 0.025f * EASE_IN_OUT.getInterpolation(beat <= 1 ? beat : 2 - beat);
            }
            canvas.scale(breath, breath, elephantX, elephantFoot);
            float left = elephantX - elephantWidth / 2;
            float top = elephantFoot - elephantHeight;
            if (elephantShadow != null) {
                paint.setColor(SHADE);
                paint.setAlpha(Math.round(stage * 0.6f * 255));
                box.set(
                    left + shadowShift[0] * shadowScale,
                    top + shadowShift[1] * shadowScale + 16 * dp,
                    left + (shadowShift[0] + elephantShadow.getWidth()) * shadowScale,
                    top + (shadowShift[1] + elephantShadow.getHeight()) * shadowScale + 16 * dp
                );
                canvas.drawBitmap(elephantShadow, null, box, paint);
                paint.setColor(Color.BLACK);
            }
            paint.setAlpha(alpha);
            box.set(left, top, left + elephantWidth, top + elephantHeight);
            canvas.drawBitmap(elephant, null, box, paint);
            paint.setAlpha(255);
            canvas.restore();
        }

        // The first frame is the launch screen of the phone: only the logo, in the middle of
        // the screen, at its size there. From it the logo rises to its place.
        float rise = part(time, 0.12f, 0.62f, RISE);
        getLocationInWindow(place);
        View root = getRootView();
        float fromX = root.getWidth() / 2f - place[0];
        float fromY = root.getHeight() / 2f - place[1];
        float fromScale = LAUNCH_LOGO_WIDTH * dp / Math.max(1, logoWidth);
        float scale = fromScale + (1 - fromScale) * rise;
        float x = fromX + (logoX - fromX) * rise;
        float y = fromY + (logoY - fromY) * rise;
        box.set(x - logoWidth * scale / 2, y - logoHeight * scale / 2, x + logoWidth * scale / 2, y + logoHeight * scale / 2);
        canvas.drawBitmap(logo, null, box, paint);

        // One pass from right to left, turning as far as a rolling ball turns, then a short
        // wait out of sight.
        if (!still && !low && time > 0.85f) {
            float pass = ((time - 0.85f) % (PASS + PASS_REST)) / PASS;
            if (pass < 1) {
                float along = ROLL.getInterpolation(pass);
                float from = width + rollerSize;
                float to = -rollerSize;
                float turn = -(width + 2 * rollerSize) / (rollerSize / 2) * along;
                canvas.save();
                canvas.translate(from + (to - from) * along - rollerSize / 2, rollerY - rollerSize / 2);
                ball(canvas, rollerSize, rollerBody, turn, true);
                canvas.restore();
            }
        }

        // The next frame, for as long as something still moves.
        if (!still || time < 1) postInvalidateOnAnimation();
    }

    /** A light in a corner of the page: an oval with the given half width and half height. */
    private void oval(Canvas canvas, float x, float y, float halfWidth, float halfHeight, Shader shade, int alpha) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(1, halfHeight / halfWidth);
        paint.setShader(shade);
        paint.setAlpha(alpha);
        canvas.drawCircle(0, 0, halfWidth, paint);
        paint.setShader(null);
        paint.setAlpha(255);
        canvas.restore();
    }

    /** The page is on: the curtain fades and leaves. */
    void lift() {
        setClickable(false);
        animate()
            .alpha(0)
            .setDuration(300)
            .withEndAction(() -> {
                if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            })
            .start();
    }
}
