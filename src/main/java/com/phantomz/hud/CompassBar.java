package com.phantomz.hud;

import static com.phantomz.hud.HudDraw.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;

/**
 * Compass after Skyrim's: a thin purple-tinted translucent bar (with a soft purple glow) and the direction letters standing
 * on it. Each end is a gold interlaced chain of three diamond rings: the ornament itself is the end of the bar, with
 * nothing else around it. The bar and ends are pre-rendered antialiased textures (smooth edges at any GUI scale); the
 * letters are thin angular strokes with a dark outline. No ticks, no pointer, no degree readout. Remnants Minimap
 * markers sit on the bar with their distance below.
 */
final class CompassBar {
    private CompassBar() {}

    private static final Logger LOG = LogManager.getLogger("PhantomZHud/Compass");
    private static final String[] NAMES = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final float VIEW = 110f, BAND = 5f, MID = 9f;
    private static final int LETTER = argb(246, 242, 228, 255);

    // texture geometry (see the generator: 6 texels per GUI unit, local x 0 = the ring next to the bar)
    private static final float TEX_D = 6f, RING_HALF = 5.6f, END_X0 = -18f, END_X1 = 14f, TEX_Y0 = -12f;
    private static final int END_W = 192, END_H = 144;
    private static final ResourceLocation TEX_LEFT = new ResourceLocation(PhantomZHud.MODID, "textures/gui/compass_end_left.png");
    private static final ResourceLocation TEX_RIGHT = new ResourceLocation(PhantomZHud.MODID, "textures/gui/compass_end_right.png");
    private static final ResourceLocation TEX_MID = new ResourceLocation(PhantomZHud.MODID, "textures/gui/compass_mid.png");

    /** How far the ornaments reach beyond the bar's half width (for the layout editor frame). */
    static final float END_REACH = 22f;

    static void render(GuiGraphics g, Font font, Player p, int sw, float scale, float partial) {
        float W = HudConfig.COMPASS_WIDTH.get();
        g.pose().pushPose();
        g.pose().translate(sw / 2f, 5f, 0);
        g.pose().scale(scale, scale, 1f);

        float half = W / 2f, ppd = W / VIEW;
        float heading = (Mth.wrapDegrees(p.getViewYRot(partial) + 180f) + 360f) % 360f;

        // bar and ends
        float originL = -half - RING_HALF, originR = half + RING_HALF;
        float joinL = originL + END_X1, joinR = originR - END_X1;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        tex(g, TEX_MID, joinL, MID + TEX_Y0, joinR - joinL, END_H / TEX_D, 1, END_H);
        tex(g, TEX_LEFT, originL + END_X0, MID + TEX_Y0, END_W / TEX_D, END_H / TEX_D, END_W, END_H);
        tex(g, TEX_RIGHT, joinR, MID + TEX_Y0, END_W / TEX_D, END_H / TEX_D, END_W, END_H);

        // letters standing on the bar (they fade out before the ornaments)
        Matrix4f m = g.pose().last().pose();
        for (int deg = 0; deg < 360; deg += 45) {
            float d = Mth.wrapDegrees(deg - heading);
            if (Math.abs(d) > VIEW / 2f) continue;
            float x = d * ppd;
            float edgeFade = PlayerBlock.clamp01((half - Math.abs(x) - 3f) / 9f);
            if (edgeFade <= 0.02f) continue;
            word(m, NAMES[deg / 45], x, MID, deg % 90 == 0 ? 8.2f : 5.6f, edgeFade);
        }

        // markers from Remnants Minimap
        if (HudConfig.COMPASS_MARKERS.get()) Markers.draw(g, font, p, heading, ppd);
        g.pose().popPose();
    }

    /** Draws a whole texture (texW x texH texels) stretched to w x h GUI units at (x, y). */
    private static void tex(GuiGraphics g, ResourceLocation t, float x, float y, float w, float h, int texW, int texH) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0f);
        g.pose().scale(w / texW, h / texH, 1f);
        g.blit(t, 0, 0, 0, 0, texW, texH, texW, texH);
        g.pose().popPose();
    }

    // ------------------------------------------------------------------------------------------ letters

    /** Strokes of each letter in a unit box (x 0..1 left to right, y 0..1 top to bottom), as polylines. */
    private static float[][] strokes(char c) {
        return switch (c) {
            case 'N' -> new float[][] {{0.1f, 1f, 0.1f, 0f, 0.9f, 1f, 0.9f, 0f}};
            case 'E' -> new float[][] {{0.9f, 0f, 0.1f, 0f, 0.1f, 1f, 0.9f, 1f}, {0.1f, 0.5f, 0.74f, 0.5f}};
            case 'S' -> new float[][] {{0.9f, 0.14f, 0.76f, 0f, 0.24f, 0f, 0.1f, 0.14f, 0.1f, 0.36f, 0.24f, 0.5f, 0.76f, 0.5f,
                    0.9f, 0.64f, 0.9f, 0.86f, 0.76f, 1f, 0.24f, 1f, 0.1f, 0.86f}};
            default -> new float[][] {{0f, 0f, 0.25f, 1f, 0.5f, 0.3f, 0.75f, 1f, 1f, 0f}};     // W
        };
    }

    /** A one or two letter word centred on (cx, cy), h tall, white strokes with a dark outline. */
    private static void word(Matrix4f m, String s, float cx, float cy, float h, float fade) {
        float cw = 0.74f * h, gap = 0.22f * h, total = s.length() * cw + (s.length() - 1) * gap;
        float sw = Math.max(0.85f, h * 0.15f);
        int white = withAlpha(LETTER, Math.round(255 * fade)), black = withAlpha(INK, Math.round(255 * fade));
        for (int pass = 0; pass < 2; pass++) {
            float wd = pass == 0 ? sw + 1.3f : sw;
            int col = pass == 0 ? black : white;
            for (int i = 0; i < s.length(); i++) {
                float ox = cx - total / 2f + i * (cw + gap), oy = cy - h / 2f;
                for (float[] st : strokes(s.charAt(i))) {
                    for (int k = 0; k + 3 < st.length; k += 2) {
                        line(m, col, ox + st[k] * cw, oy + st[k + 1] * h, ox + st[k + 2] * cw, oy + st[k + 3] * h, wd);
                    }
                    for (int k = 0; k < st.length; k += 2) diamondFill(m, col, ox + st[k] * cw, oy + st[k + 1] * h, wd * 0.5f, wd * 0.5f);
                }
            }
        }
    }

    /** Remnants Minimap markers by reflection; switches itself off after repeated failures. */
    private static final class Markers {
        private static boolean failed;
        private static int errors;
        private static Method sessionM, dimM, inDim, tint, iconM, uiIcon, artLoad;
        private static boolean iconsOk;
        private static int iconErrors;
        private static Field markersF, hiddenF, xF, yF, zF, hasYF, kindF, nameF;
        private static boolean init;

        static void draw(GuiGraphics g, Font font, Player p, float heading, float ppd) {
            if (failed || !ModList.get().isLoaded("remnantminimaps")) return;
            try {
                if (!init) {
                    Class<?> rc = Class.forName("io.nightbeam.remnantminimaps.client.RemnantClient");
                    sessionM = rc.getMethod("session");
                    dimM = rc.getMethod("currentDimension");
                    Class<?> ms = Class.forName("io.nightbeam.remnantminimaps.client.session.MapSession");
                    markersF = ms.getField("markers");
                    Class<?> store = Class.forName("io.nightbeam.remnantminimaps.core.marker.MarkerStore");
                    inDim = store.getMethod("inDimension", String.class);
                    Class<?> mk = Class.forName("io.nightbeam.remnantminimaps.core.marker.Marker");
                    hiddenF = mk.getField("hidden");
                    xF = mk.getField("x");
                    yF = mk.getField("y");
                    zF = mk.getField("z");
                    hasYF = mk.getField("hasY");
                    kindF = mk.getField("kind");
                    nameF = mk.getField("name");
                    tint = mk.getMethod("tint");
                    try { // Remnants' own icon painter, so the compass shows exactly the marker's icon
                        Class<?> ic = Class.forName("io.nightbeam.remnantminimaps.core.marker.MarkerIcon");
                        iconM = mk.getMethod("icon");
                        uiIcon = Class.forName("io.nightbeam.remnantminimaps.client.ui.Ui")
                                .getMethod("icon", GuiGraphics.class, ic, float.class, float.class, float.class, int.class, float.class);
                        artLoad = Class.forName("io.nightbeam.remnantminimaps.client.render.gfx.Art").getMethod("ensureLoaded");
                        iconsOk = true;
                    } catch (Throwable t) {
                        LOG.warn("Remnants marker icons unavailable, using diamonds: {}", t.toString());
                    }
                    init = true;
                }
                Object session = sessionM.invoke(null);
                String dim = (String) dimM.invoke(null);
                if (session == null || dim == null) return;
                Object store = markersF.get(session);
                if (store == null) return;
                List<?> list = new ArrayList<>((List<?>) inDim.invoke(store, dim));
                double range = HudConfig.COMPASS_RANGE.get(), vlim = HudConfig.COMPASS_VERTICAL.get();
                boolean deaths = HudConfig.COMPASS_DEATHS.get();
                for (Object mk : list) {
                    if (hiddenF.getBoolean(mk)) continue;
                    if (!deaths && String.valueOf(kindF.get(mk)).equals("DEATH")) continue;
                    double dx = xF.getInt(mk) + 0.5 - p.getX(), dz = zF.getInt(mk) + 0.5 - p.getZ();
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (range > 0 && dist > range) continue;
                    if (vlim > 0 && hasYF.getBoolean(mk) && Math.abs(yF.getInt(mk) - p.getY()) > vlim) continue;
                    float bearing = (float) Math.toDegrees(Math.atan2(dx, -dz));
                    float d = Mth.wrapDegrees(bearing - heading);
                    if (Math.abs(d) > VIEW / 2f - 3f) continue;
                    float x = d * ppd;
                    int rgb = ((Integer) tint.invoke(mk)) & 0xFFFFFF;
                    int col = 0xFF000000 | rgb;
                    Matrix4f m = g.pose().last().pose();
                    boolean drew = false;
                    if (iconsOk && HudConfig.COMPASS_ICONS.get()) {
                        try {
                            artLoad.invoke(null);
                            diamondFill(m, withAlpha(INK, 170), x, MID, 5.6f, 5.6f);
                            diamondLine(m, withAlpha(GOLD, 200), x, MID, 5.6f, 5.6f, 0.5f);
                            uiIcon.invoke(null, g, iconM.invoke(mk), x, (float) MID, 9.5f, rgb, 1f);
                            drew = true;
                            iconErrors = 0;
                        } catch (Throwable t) {
                            if (++iconErrors >= 3) {
                                iconsOk = false;
                                LOG.warn("Remnants marker icons disabled on the compass: {}", t.toString());
                            }
                        }
                    }
                    if (!drew) {
                        diamondFill(m, INK, x, MID, 4.2f, 4.2f);
                        diamondFill(m, col, x, MID, 3.1f, 3.1f);
                        diamondLine(m, withAlpha(GOLD, 230), x, MID, 4.2f, 4.2f, 0.6f);
                    }
                    String s = dist >= 1000 ? String.format("%.1fk", dist / 1000.0) : Math.round(dist) + "m";
                    g.pose().pushPose();
                    g.pose().translate(x, MID + (drew ? 6.6f : 5.4f), 0);
                    g.pose().scale(0.5f, 0.5f, 1f);
                    g.drawString(font, s, Math.round(-font.width(s) / 2f), 0, BONE, true);
                    g.pose().popPose();
                }
                errors = 0;
            } catch (Throwable t) {
                if (++errors >= 5) {
                    failed = true;
                    LOG.warn("Remnants markers disabled on the compass: {}", t.toString());
                }
            }
        }
    }
}
