package character.yuki;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 九十九由基 · 3D 核心着色器注册器：
 * <ul>
 *   <li>{@link #starRage}（{@code yuki_star_rage}）：加法辉光 3D 能量着色器（马赫空爆锥、刀风弧面、星轨环面、奇点核、Voronoi 空间破碎、黑洞螺旋流）；</li>
 *   <li>{@link #garudaBone}（{@code yuki_garuda_bone}）：实体光照 3D 骨节式神「凰轮」着色器（三点光照、象牙骨节与熔金关节缝、金边菲涅耳）。</li>
 * </ul>
 * <p>由 {@code ClientBootstrap} 手工注册到 mod 总线，禁止加 {@code @Mod.EventBusSubscriber}；
 * 专用服务端不会加载本类。
 */
public final class YukiShaders {
    public static ShaderInstance starRage;
    public static ShaderInstance garudaBone;
    private static boolean warned;

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        starRage = null;
        garudaBone = null;
        warned = false;
        try {
            event.registerShader(
                new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "yuki_star_rage"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                shader -> starRage = shader
            );
            event.registerShader(
                new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "yuki_garuda_bone"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                shader -> garudaBone = shader
            );
        } catch (IOException | RuntimeException ex) {
            if (!warned) {
                warned = true;
                LogUtils.getLogger().warn("[九十九着色器] 3D 着色器加载失败，自动回退原版顶点着色器", ex);
            }
        }
    }

    private YukiShaders() {}
}
