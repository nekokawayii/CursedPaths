package character.sukuna;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 宿傩领域「伏魔御厨子」专用 Core Shader 注册器：
 * <ul>
 *   <li>{@link #sky}（{@code sukuna_shrine_sky}）：360° 血色炼狱穹顶、天顶凶煞日蚀旋涡与高空斩痕裂隙；</li>
 *   <li>{@link #slash}（{@code sukuna_shrine_slash}）：3D 高对比度白炽/猩红锋刃、地面血纹斩痕刻蚀、神龛破土冲击穹壳。</li>
 * </ul>
 * <p>由 {@code ClientBootstrap} 手工注册到 mod 总线，禁止加 {@code @Mod.EventBusSubscriber}；
 * 专用服务端不会加载本类。</p>
 */
public final class SukunaDomainShaders {
    public static ShaderInstance sky;
    public static ShaderInstance slash;
    private static boolean warned;

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        sky = null;
        slash = null;
        warned = false;
        try {
            event.registerShader(
                new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "sukuna_shrine_sky"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                shader -> sky = shader
            );
            event.registerShader(
                new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "sukuna_shrine_slash"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                shader -> slash = shader
            );
        } catch (IOException | RuntimeException ex) {
            if (!warned) {
                warned = true;
                LogUtils.getLogger().warn("[伏魔御厨子着色器] 加载失败，将自动回退至原版渲染通路", ex);
            }
        }
    }

    private SukunaDomainShaders() {}
}
