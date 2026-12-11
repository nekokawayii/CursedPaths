package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** 由模组构造器在客户端显式调用，不依赖自动扫描来接入关键渲染事件。 */
public final class ClientBootstrap {
    private static boolean installed;

    public static void install() {
        if(installed)return;
        installed=true;
        character.CharacterClient.install();
        var modBus=FMLJavaModLoadingContext.get().getModEventBus();
        modBus.register(Client.Registration.class);
        modBus.register(TenShadowsClient.Registration.class);
        modBus.addListener(DismantleMotionClient.Registration::layers);
        modBus.addListener(FinalePoseClient.Registration::layers);
        modBus.addListener(MeleeComboClient.Registration::layers);
        modBus.register(GojoOpticsClient.Registration.class);
        modBus.register(GojoVoidClient.Registration.class);
        modBus.addListener(YukiBlackHoleClient.Registration::shaders);
        modBus.addListener(SkillBlackHole::register);
        modBus.register(BloodClient.Registration.class);
        modBus.addListener(BloodRealmRenderer::shaders);
        modBus.addListener(FurnaceMaxRenderer::registerShaders);
        Network.motionReceiver=DismantleMotionClient::receive;
        MeleeCombo.receiver=MeleeComboClient::receive;
        modBus.addListener(EntityRendererRegistry::register);
        modBus.addListener(EventPriority.LOWEST,EntityRendererRegistry::afterReload);
        modBus.addListener(TenkaPendantClient::layers);
        modBus.addListener(RitualClient::register);
        modBus.addListener(CurseModelReload::register);
        modBus.addListener(HakariClient::overlay);
        ExpeditionProgress.receiver=RitualClient::progress;
        // r469 修 r463 漏注册：r463 把 50 个客户端类的 @Mod.EventBusSubscriber 改成手动注册，
        // 但只在下面 gameBus 里补了一小部分，剩下 40 个类的 @SubscribeEvent 从此再也没被调用过
        // —— 表现就是「所有自绘贴图特效（RenderLevelStageEvent 里画的那批）全没了，只剩 Photon 自己的粒子」。
        // 这里按事件总线分组补齐；ClientBootstrap 只在 Dist.CLIENT 调用，专用服务端不会加载这些类。
        modBus.register(ConfigClient.class);              // FMLClientSetupEvent：配置界面兜底挂载
        modBus.register(FistParticleClient.class);        // RegisterParticleProvidersEvent：附拳火焰粒子
        modBus.register(TojiActions.class);               // FMLClientSetupEvent：甚尔动作组
        modBus.register(TojiOverlay.class);               // RegisterGuiOverlaysEvent：QTE 覆盖层
        modBus.register(character.mahito.MahitoArmsClient.class);   // EntityRenderersEvent.AddLayers：真人的手臂层
        modBus.register(character.jogo.JogoDomainShaders.class);    // RegisterShadersEvent：漏壶领域贴图材质
        modBus.register(character.yuki.YukiShaders.class);          // RegisterShadersEvent：九十九由基 3D 星之怒与凰轮着色器
        modBus.register(character.sukuna.SukunaDomainShaders.class);// RegisterShadersEvent：宿傩伏魔御厨子穹顶与立体斩击着色器
        modBus.register(WallpaperSlash.Registration.class);          // RegisterShadersEvent：壁纸斩击专用材质
        modBus.register(FistFlameClient.Registration.class);         // EntityRenderersEvent.AddLayers：附拳手臂层
        modBus.register(DomainWorldRenderer.Setup.class);            // FMLClientSetupEvent：领域快照接收器接线

        var gameBus=MinecraftForge.EVENT_BUS;
        gameBus.register(BlackFlashClient.class);
        gameBus.register(KurisuVisuals.class);
        gameBus.register(KurisuHornRender.class);
        gameBus.register(KurisuSkillRender.class);
        gameBus.register(KurisuSwordRender.class);
        gameBus.register(KurisuDomainRender.class);
        gameBus.register(Client.class);
        gameBus.register(TenShadowsClient.class);
        gameBus.register(ShadowClient.class);
        modBus.register(ShadowClient.Registration.class);
        ShadowSystem.receiver=ShadowClient::receive;
        ShadowSystem.fxReceiver=ShadowClient::effect;
        gameBus.register(DismantleMotionClient.class);
        gameBus.register(FinaleClient.class);
        gameBus.register(FinalePoseClient.class);
        gameBus.register(CastHands.class);
        gameBus.register(HakariVisuals.class);
        gameBus.register(HakariClient.class);
        gameBus.register(ClientInput.class);
        gameBus.register(MeleeComboClient.class);
        gameBus.register(GojoOpticsClient.class);
        gameBus.register(YukiBlackHoleClient.class);
        gameBus.register(BloodClient.class);
        gameBus.register(DeathStarClient.class);
        gameBus.register(BloodRealmRenderer.class);
        gameBus.register(TenkaPendantClient.class);
        gameBus.register(ThousandMileChainClient.class);
        ThousandMileChain.receiver=ThousandMileChainClient::receive;
        // ---- r469 补齐：r463 漏注册的自绘特效类（RenderLevelStageEvent / RenderGuiOverlayEvent / ViewportEvent）----
        // 这一批就是「贴图特效」的实际绘制者：五条的柱体光轴与白环、无量空处的黑洞画布、漏壶/真人/七海/直哉/
        // 鹿紫云/石流龙/东堂的顶点贴图通路、宿傩的斩击轨迹、甚尔的 QTE 圈、虎杖的咒力环。
        // 缺了它们的注册，画面上就只剩 Photon 发射器自己生成的粒子云。
        gameBus.register(GojoBeamClient.class);
        gameBus.register(GojoBlastClient.class);
        gameBus.register(GojoBranchClient.class);
        gameBus.register(GojoTrailClient.class);
        gameBus.register(GojoVoidClient.class);
        gameBus.register(character.jogo.JogoFxClient.class);
        gameBus.register(character.yuki.YukiVisuals.class);
        gameBus.register(character.sukuna.SukunaDomainVisuals.class);
        gameBus.register(character.domain.DomainIntroClient.class);
        gameBus.register(character.mahito.MahitoVisuals.class);
        gameBus.register(character.mahito.TransformedScaleClient.class);
        gameBus.register(NetBranchVisuals.class);
        gameBus.register(SoulClient.class);
        gameBus.register(SlashImpactClient.class);
        gameBus.register(VoidBossClient.class);
        gameBus.register(RuinClient.class);
        gameBus.register(MahoragaWheelRenderer.class);
        gameBus.register(MahoragaCombatVisuals.class);
        gameBus.register(MahoragaHudOverlay.class);
        gameBus.register(FurnaceMaxRenderer.class);
        gameBus.register(FurnaceMaxPoseClient.class);
        gameBus.register(IwateAtmosphere.class);
        gameBus.register(ShinbukeVisuals.class);
        gameBus.register(NaoyaVisuals.class);
        gameBus.register(TodoVisuals.class);
        gameBus.register(RatioVisuals.class);
        gameBus.register(RyuVisuals.class);
        gameBus.register(KashimoVisuals.class);
        gameBus.register(FistFlameClient.class);
        gameBus.register(TojiQteVisuals.class);
        gameBus.register(PossessionClient.class);
        gameBus.register(CompactHealthBar.class);
        gameBus.register(AimAssistClient.class);
        gameBus.register(AuthorityClient.class);
        gameBus.register(DomainClashClient.class);
        gameBus.register(DomainWorldRenderer.class);
        gameBus.register(ObserverClient.class);
        gameBus.register(ObserverFight.class);
        gameBus.register(WallpaperClient.class);
        gameBus.register(CreativeRestorerClient.class);
        gameBus.register(YujiFxClient.class);
        character.shinjuku.ShinjukuClient.install();
        gameBus.register(character.shinjuku.ShinjukuClient.class);
        gameBus.addListener(EntityRendererRegistry::login);
        gameBus.addListener(EntityRendererRegistry::logout);
        gameBus.addListener(EventPriority.LOWEST,EntityRendererRegistry::entityJoined);
        gameBus.addListener(EventPriority.LOWEST,EntityRendererRegistry::beforeFrame);
        gameBus.addListener(EventPriority.LOWEST,EntityRendererRegistry::beforeEntities);
        LogUtils.getLogger().info("[宿傩渲染 r127] 实体、解动作、终式、结印与八段体术已从模组入口接入。");
    }
    private ClientBootstrap() {}
}
