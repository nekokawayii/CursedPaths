package cn.blockforge.generated.nnnnr1201forge2;

import character.hakari.HakariFx;
import character.hakari.HakariState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Jackpot state is per actor; only the local caster changes their skill wheel. */
public final class HakariClient {
    private static final int WIN_TICKS = 5020;
    private static final ResourceLocation DESATURATE = new ResourceLocation(GeneratedMod.MOD_ID, "shaders/post/hakari_reversal.json");
    private static final Map<Integer, Long> nearbyWinners = new HashMap<>();
    private static final Map<String, SoundEvent> sounds = new HashMap<>();
    private static ClientLevel currentLevel;
    private static long slotUntil, jackpotUntil, errorUntil, reversalUntil, flashUntil;
    private static JackpotLoop music;
    private static PostChain reversalPost;
    private static Object postResources;
    private static int postWidth, postHeight;
    private static boolean postFailed;
    private static final class JackpotLoop extends AbstractSoundInstance {
        JackpotLoop() {
            super(cue("jackpot_loop"), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            relative = true;
            attenuation = Attenuation.NONE;
            looping = true;
            volume = 1f; // Honour the user's master/player sound sliders.
        }
    }

    private static SoundEvent cue(String name) {
        return sounds.computeIfAbsent(name, key -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GeneratedMod.MOD_ID, "hakari_" + key)));
    }

    static void sound(String name, Vec3 at, float volume) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(cue(name).getLocation(), SoundSource.PLAYERS,
            volume, 1f, SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.LINEAR, at.x, at.y, at.z, false));
    }

    public static void receive(Network.Effect e) {
        var mc = Minecraft.getInstance();
        if (currentLevel != mc.level) changeLevel(mc);
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        boolean owner = e.owner() == mc.player.getId();
        boolean near = e.position().distanceToSqr(mc.player.position()) <= 56 * 56;
        switch (e.kind()) {
            // Keep the original domain's progress messages and audience.
            case HakariFx.SLOT -> {
                slotUntil = Math.max(slotUntil, now + Math.max(10, e.life()));
                if (e.size() >= 0) {
                    HakariState.luck = (int) e.size();
                    HakariState.reel0 = mc.level.random.nextInt(4);
                    HakariState.reel1 = mc.level.random.nextInt(4);
                    HakariState.reel2 = mc.level.random.nextInt(4);
                }
            }
            case HakariFx.JACKPOT, HakariFx.JACKPOT_SYNC -> {
                long until = now + Math.max(1, e.life());
                HakariVisuals.jackpot(e, now);
                nearbyWinners.put(e.owner(), until);
                if (owner) {
                    jackpotUntil = until;
                    HakariState.jackpot = true;
                    HakariState.reel0 = HakariState.reel1 = HakariState.reel2 = 0;
                }
                if (e.kind() == HakariFx.JACKPOT) {
                    HakariVisuals.add(e, mc.level);
                    if (near || owner) {
                        flashUntil = now + 12;
                        sound("jackpot", e.position(), 1f);
                        Client.shake(4);
                    }
                }
            }
            case HakariFx.JACKPOT_END -> {
                HakariVisuals.endJackpot(e.owner());
                nearbyWinners.remove(e.owner());
                if (owner) { jackpotUntil = 0; HakariState.jackpot = false; }
            }
            case HakariFx.CHEAT -> {
                HakariVisuals.add(e, mc.level);
                if (owner) {
                    HakariState.luck = 0;
                    errorUntil = now + 24;
                }
            }
            case HakariFx.REVERSAL -> {
                HakariVisuals.add(e, mc.level);
                if (owner) { reversalUntil = now + 32; Client.shake(4); }
            }
            default -> HakariVisuals.add(e, mc.level);
        }
    }

    static void clear() { changeLevel(Minecraft.getInstance()); }

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (currentLevel != mc.level) changeLevel(mc);
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        HakariVisuals.tick(mc.level);
        if (jackpotUntil != 0 && (now >= jackpotUntil || !mc.player.isAlive())) {
            jackpotUntil = 0;
            HakariState.jackpot = false;
        }
        nearbyWinners.entrySet().removeIf(entry -> entry.getValue() <= now ||
            (mc.level.getEntity(entry.getKey()) != null && !mc.level.getEntity(entry.getKey()).isAlive()));
        boolean shouldPlay = mc.player.isAlive() && mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0
            && mc.options.getSoundSourceVolume(SoundSource.PLAYERS) > 0 && nearbyWinners.keySet().stream().anyMatch(id -> {
                var winner = mc.level.getEntity(id);
                return winner != null && winner.distanceToSqr(mc.player) <= 48 * 48;
            });
        if (shouldPlay && music != null && now % 20 == 0 && !mc.getSoundManager().isActive(music)) stopMusic(mc);
        if (shouldPlay && music == null) {
            music = new JackpotLoop();
            mc.getSoundManager().play(music);
        } else if (!shouldPlay && music != null) stopMusic(mc);
    }

    private static void stopMusic(Minecraft mc) {
        if (music != null) mc.getSoundManager().stop(music);
        music = null;
    }

    private static void changeLevel(Minecraft mc) {
        currentLevel = mc.level;
        stopMusic(mc);
        nearbyWinners.clear();
        HakariState.reset();
        slotUntil = jackpotUntil = flashUntil = reversalUntil = errorUntil = 0;
        HakariVisuals.clear();
        closePost();
        postResources = null;
        postFailed = false;
    }

    private static void closePost() {
        if (reversalPost != null) reversalPost.close();
        reversalPost = null;
        postWidth = postHeight = 0;
    }

    /** Separate post-chain: never switches off another mod's/vanilla's active GameRenderer effect. */
    @SubscribeEvent public static void beforeGui(RenderGuiEvent.Pre event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || reversalUntil - mc.level.getGameTime() <= 22) return;
        if (postResources != mc.getResourceManager()) {
            closePost(); postResources = mc.getResourceManager(); postFailed = false;
        }
        if (postFailed) return;
        var main = mc.getMainRenderTarget();
        try {
            if (reversalPost == null) reversalPost = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, DESATURATE);
            if (postWidth != main.width || postHeight != main.height) {
                reversalPost.resize(main.width, main.height);
                postWidth = main.width; postHeight = main.height;
            }
            reversalPost.process(event.getPartialTick());
        } catch (Exception ex) {
            closePost(); postFailed = true;
            LogUtils.getLogger().warn("Cannot run Hakari reversal grayscale", ex);
        } finally {
            main.bindWrite(true);
            RenderSystem.depthFunc(515);
        }
    }

    static void overlay(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("sukuna_hakari_slot", (gui, g, partial, w, h) -> {
            var mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || mc.options.hideGui) return;
            long now = mc.level.getGameTime();
            double flash = Math.max(0, (flashUntil - now - partial) / 12d);
            if (flash > 0) g.fill(0, 0, w, h, HakariMesh.col(0xffc64d, 108 * flash * flash));
            long error = errorUntil - now;
            if (error > 0) error(g, w, h, now, error);
            var font = mc.font;
            long left = jackpotUntil - now;
            long rev = reversalUntil - now;
            if (left <= 0 && slotUntil <= now && rev <= 0) return;
            int box = Math.min(170, w - 12), x = (w - box) / 2, y = 8;
            if (box < 80) return;
            int stroke = left > 0 ? 0xffffcd55 : 0xffff5873;
            g.fill(x, y, x + box, y + 41, 0xe91a1225);
            g.renderOutline(x, y, box, 41, stroke);
            if (left > 0) {
                int sec = (int) ((left + 19) / 20);
                String timer = String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
                g.drawCenteredString(font, "JACKPOT  " + timer, w / 2, y + 5, 0xffe58c);
                if (rev > 0) reels(g, w / 2, y + 17, rev > 16, now);
                else g.drawCenteredString(font, "7  •  7  •  7", w / 2, y + 17, 0xffad4d);
                g.fill(x + 7, y + 32, x + box - 7, y + 36, 0xff422f34);
                g.fill(x + 7, y + 32, x + 7 + (int) ((box - 14) * Math.min(1, left / (double) WIN_TICKS)), y + 36, stroke);
            } else {
                g.drawCenteredString(font, "老虎机 " + HakariState.luck + " / 30", w / 2, y + 5, 0xffced3);
                String[] faces = {"7", "★", "BAR", "◆"};
                drawReels(g, w / 2, y + 17, faces[HakariState.reel0], faces[HakariState.reel1], faces[HakariState.reel2]);
                g.fill(x + 7, y + 32, x + box - 7, y + 35, 0xff422f34);
                g.fill(x + 7, y + 32, x + 7 + (int) ((box - 14) * Math.min(1, HakariState.luck / 30d)), y + 35, stroke);
            }
            if (rev > 0) {
                g.drawCenteredString(font, "逆转反击", w / 2, h / 2 + 22, 0xffeab1);
                if (rev > 14 && mc.gameMode != null && mc.gameMode.canHurtPlayer()) {
                    int color = HakariMesh.col(0xffde81, (rev - 14) * (rev % 4 < 2 ? 8 : 4));
                    int yHealth = h - (mc.player.getArmorValue() > 0 ? 51 : 41);
                    g.renderOutline(w / 2 - 93, yHealth, 86, h - yHealth - 28, color);
                }
            }
        });
    }

    private static void reels(GuiGraphics g, int x, int y, boolean rolling, long now) {
        if (!rolling) { drawReels(g, x, y, "7", "7", "7"); return; }
        String[] symbols = {"7", "★", "BAR", "◆"};
        drawReels(g, x, y, symbols[(int) (now & 3)], symbols[(int) ((now + 1) & 3)], symbols[(int) ((now * 3 + 2) & 3)]);
    }

    private static void drawReels(GuiGraphics g, int x, int y, String a, String b, String c) {
        var font = Minecraft.getInstance().font;
        String[] text = {a, b, c};
        for (int i = 0; i < 3; i++) {
            int edge = x + (i - 1) * 31;
            g.fill(edge - 14, y - 1, edge + 14, y + 11, 0xff462635);
            g.drawCenteredString(font, text[i], edge, y, 0xffdf88);
        }
    }

    private static void error(GuiGraphics g, int w, int h, long now, long left) {
        int red = HakariMesh.col(0xf0224b, Math.min(200, left * 13));
        for (int i = 0; i < 12; i++) {
            int y = 4 + Math.floorMod(i * 83 + now * (i % 3 + 1), Math.max(1, h - 8));
            int len = 7 + (int) ((now * 7 + i * 41) & 31);
            g.fill(0, y, len, y + (i % 3) + 1, red);
            g.fill(w - len, y + 5, w, y + 7, red);
        }
        g.fillGradient(0, 0, w, 13, HakariMesh.col(0xaa052d, 133), 0x00aa052d);
        var font = Minecraft.getInstance().font;
        g.drawString(font, "ERROR // REEL 05", 8, h / 3, 0xffff5575);
        g.drawString(font, "E_3005", Math.max(6, w - 47), h * 2 / 3, 0xffff5575);
    }

    private HakariClient() {}
}
