package cn.blockforge.generated.nnnnr1201forge2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent.BossBarColor;
import net.minecraft.world.BossEvent.BossBarOverlay;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.registries.ForgeRegistries;

public final class MahoragaEntity extends Monster {
   public static final double HEALTH = 400000.0D;
   public static final double ARMOR = 24.0D;
   public static final int CELLS = 4;
   public static final int FLEE_RANGE = 500;
   public static final int CLEAR_RANGE = 64;
   public static final int HITS_PER_TURN = 6;
   public static final int CLEAR_HITS = 24;
   private static final int HIT_GAP = 4;
   public static final int ADAPT_TICKS = 1200;
   public static final int ADAPT_MAX = 6;
   public static final double ADAPT_DAMAGE = 0.2D;
   public static final double ALLY_HEALTH = 2400.0D;
   public static final int OWN_CLEAR = MahoragaAdaptStore.CLEAR;
   public static final int OWN_MASK_BITS = 24;

   // ---- 动作编号（0..7 兼容旧编号；8..12 为新增动作） ----
   public static final int ACT_NONE = 0;
   public static final int ACT_EMERGE = 1;
   public static final int ACT_CLEAVE = 2;       // 出厂：退魔·竖劈
   public static final int ACT_SWEEP = 3;        // 出厂：退魔·旋斩横扫
   public static final int ACT_SLAM = 4;         // 出厂：神将·震地重砸
   public static final int ACT_THRUST = 5;       // 出厂：退魔·迅捷突刺
   public static final int ACT_LEAP = 6;         // 出厂（重做）：神将·飞跃重砸
   public static final int ACT_WHEEL = 7;        // 保留兼容
   public static final int ACT_RUSH_COMBO = 8;   // 出厂（新增）：八握·突进连斩
   public static final int ACT_SWORD_WAVE = 9;   // 1阶适应解锁：退魔·正能量剑气
   public static final int ACT_WHEEL_PULSE = 10; // 1阶适应解锁：法轮·适应震荡波
   public static final int ACT_BARRAGE = 11;     // 2阶适应解锁：八握·连环正能量斩雨
   public static final int ACT_WORLD_SLASH = 12; // 2阶适应解锁：适应·断界裂斩

   public static final int RITUAL_NONE = 0;
   public static final int RITUAL_RUNNING = 1;
   public static final int RITUAL_FAILED = 2;
   public static final int RITUAL_DONE = 3;

   private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> AGE = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> IMMUNE = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> OWN_MASK = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> ALLY = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> WHEEL = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> CELL = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> RITUAL = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> LEAP_AIR = SynchedEntityData.defineId(MahoragaEntity.class, EntityDataSerializers.INT);

   private final ServerBossEvent bar = new ServerBossEvent(Component.literal("\u516b\u63e1\u5251\u5f02\u6212\u795e\u5c06\u00b7\u9b54\u865a\u7f57"), BossBarColor.YELLOW, BossBarOverlay.NOTCHED_20);
   private final int[] hits = new int[AttackTypes.SLOTS];
   private final int[] lastHit = new int[AttackTypes.SLOTS];
   private UUID summoner;
   private int rest;
   private int leapCooldown;
   private int rushCooldown;
   private int waveCooldown;
   private int pulseCooldown;
   private int barrageCooldown;
   private int worldSlashCooldown;
   private int wheelFlash;
   private int wheelSpin;
   private int lastAction;
   private int comboStreak;
   private int lastCombatTick;
   private boolean leapSlammed;
   private boolean pulseRequested;
   private Vec3 lockedAim = Vec3.ZERO;
   private long ritualStart;
   private UUID allyOwner;
   private int ownerFriendlyNotice;
   private final Map<String, Integer> ownHits = new HashMap<>();

   public MahoragaEntity(EntityType<? extends Monster> type, Level level) {
      super(type, level);
      this.setPersistenceRequired();
      this.xpReward = 8000;
   }

   public static void attributes(EntityAttributeCreationEvent e) {
      e.put((EntityType)VoidContent.MAHORAGA.get(), Monster.createMonsterAttributes()
         .add(Attributes.MAX_HEALTH, HEALTH)
         .add(Attributes.ARMOR, ARMOR)
         .add(Attributes.MOVEMENT_SPEED, 0.34D)
         .add(Attributes.ATTACK_DAMAGE, 50.0D)
         .add(Attributes.FOLLOW_RANGE, 160.0D)
         .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
         .build());
   }

   protected void defineSynchedData() {
      super.defineSynchedData();
      this.entityData.define(ACTION, 0);
      this.entityData.define(AGE, 0);
      this.entityData.define(IMMUNE, 0);
      this.entityData.define(OWN_MASK, 0);
      this.entityData.define(ALLY, 0);
      this.entityData.define(WHEEL, -1);
      this.entityData.define(CELL, 0);
      this.entityData.define(RITUAL, 0);
      this.entityData.define(STAGE, 0);
      this.entityData.define(LEAP_AIR, 0);
   }

   public int action() { return this.entityData.get(ACTION); }
   public int actionAge() { return this.entityData.get(AGE); }
   public int immuneMask() { return this.entityData.get(IMMUNE); }
   public int wheelType() { return this.entityData.get(WHEEL); }
   public int wheelCells() { return this.entityData.get(CELL); }
   public int ritualState() { return this.entityData.get(RITUAL); }
   public int adaptStage() { return this.entityData.get(STAGE); }
   public boolean leapAirborne() { return this.entityData.get(LEAP_AIR) != 0; }

   private void setAction(int action) {
      if (action != ACT_NONE) {
         this.lastAction = action;
      }
      this.entityData.set(ACTION, action);
      this.entityData.set(AGE, 0);
      this.entityData.set(LEAP_AIR, 0);
      this.leapSlammed = false;
      this.lockedAim = this.getLookAngle();
   }

   private void syncWheel(int type, int cells) {
      this.entityData.set(WHEEL, type);
      this.entityData.set(CELL, cells);
   }

   private void pushMask() {
      int mask = 0;
      for (int i = 0; i < this.hits.length; i++) {
         if (this.hits[i] >= CLEAR_HITS) mask |= 1 << i;
      }
      this.entityData.set(IMMUNE, mask);
      this.updateAdaptStage(true);
   }

   /** 计算并同步魔虚罗演化阶段（0=初现, 1=一阶演化, 2=二阶演化）。 */
   private void updateAdaptStage(boolean announceUpgrade) {
      if (this.level().isClientSide) return;
      int nextStage;
      if (this.ally()) {
         int completed = 0;
         int totalOwnHits = 0;
         for (Map.Entry<String, Integer> e : this.ownHits.entrySet()) {
            int th = e.getKey().startsWith(MahoragaAdaptStore.TAKEN) ? MahoragaAdaptStore.IMMUNE : OWN_CLEAR;
            if (e.getValue() >= th) completed++;
            totalOwnHits += e.getValue();
         }
         nextStage = (completed >= 2 || totalOwnHits >= 36) ? 2 : (completed >= 1 || totalOwnHits >= 10) ? 1 : 0;
      } else {
         int fullAdapted = Integer.bitCount(this.immuneMask());
         int totalTurns = 0;
         for (int h : this.hits) totalTurns += h / HITS_PER_TURN;
         nextStage = (fullAdapted >= 2 || totalTurns >= 4) ? 2 : (fullAdapted >= 1 || totalTurns >= 2) ? 1 : 0;
      }
      int prev = this.adaptStage();
      if (nextStage != prev) {
         this.entityData.set(STAGE, nextStage);
         if (announceUpgrade && nextStage > prev) {
            this.fx(MahoragaVisuals.FX_ADAPT_SURGE, this.position().add(0.0D, this.getBbHeight() + 0.5D, 0.0D), Vec3.ZERO, (float)(nextStage + 1), 28, nextStage + 1L);
            MahoragaVisuals.banner(this.server(), this.getId(), this.position(), nextStage == 1 ? 2 : 3, 0, nextStage * 2, 0, (float)nextStage);
            this.level().playSound(null, this.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.2F, nextStage == 2 ? 1.45F : 1.15F);
            this.level().playSound(null, this.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.0F, nextStage == 2 ? 1.15F : 0.85F);
            if (nextStage == 1) {
               this.announce("\u9b54\u865a\u7f57 \u00b7 \u4e00\u9636\u9002\u5e94\u6f14\u5316\uff1a\u89e3\u9501\u300c\u9000\u9b54\u00b7\u6b63\u80fd\u91cf\u5251\u6c14\u300d\u4e0e\u300c\u6cd5\u8f6e\u00b7\u9002\u5e94\u9707\u8361\u6ce2\u300d");
            } else if (nextStage >= 2) {
               this.announce("\u9b54\u865a\u7f57 \u00b7 \u4e8c\u9636\u6781\u81f4\u6f14\u5316\uff1a\u89e3\u9501\u300c\u516b\u63e1\u00b7\u8fde\u73af\u65a9\u96e8\u300d\u4e0e\u300c\u9002\u5e94\u00b7\u65ad\u754c\u88c2\u65a9\u300d");
            }
         }
      }
   }

   public boolean adapted(String type) {
      int i = AttackTypes.index(type);
      return i >= 0 && this.hits[i] >= CLEAR_HITS;
   }

   public int hits(String type) {
      int i = AttackTypes.index(type);
      return i < 0 ? 0 : this.hits[i];
   }

   public UUID summoner() { return this.summoner; }

   public void addAdditionalSaveData(CompoundTag tag) {
      super.addAdditionalSaveData(tag);
      tag.putIntArray("MahoHits", this.hits);
      tag.putBoolean("MahoHitsPerTurn6", true);
      tag.putInt("MahoRitual", this.ritualState());
      tag.putLong("MahoRitualStart", this.ritualStart);
      tag.putInt("MahoOwnClear", 6);
      CompoundTag own = new CompoundTag();
      for (Map.Entry<String, Integer> e : this.ownHits.entrySet()) {
         own.putInt(e.getKey(), e.getValue());
      }
      tag.put("MahoOwn", own);
      tag.putBoolean("MahoAlly", this.ally());
      if (this.allyOwner != null) tag.putUUID("MahoAllyOwner", this.allyOwner);
      if (this.summoner != null) tag.putUUID("MahoSummoner", this.summoner);
   }

   public void readAdditionalSaveData(CompoundTag tag) {
      super.readAdditionalSaveData(tag);
      int[] saved = tag.getIntArray("MahoHits");
      for (int i = 0; i < Math.min(saved.length, this.hits.length); ++i) {
         this.hits[i] = tag.getBoolean("MahoHitsPerTurn6")
            ? Math.max(0, Math.min(CLEAR_HITS, saved[i]))
            : Math.min(4, Math.max(0, saved[i])) * 6;
      }
      this.entityData.set(RITUAL, tag.getInt("MahoRitual"));
      this.ritualStart = tag.getLong("MahoRitualStart");
      this.ownHits.clear();
      CompoundTag own = tag.getCompound("MahoOwn");
      for (String key : own.getAllKeys()) {
         String slot = normalizeSlot(key);
         if (slot != null) {
            this.ownHits.put(slot, Math.max(0, Math.min(MahoragaAdaptStore.IMMUNE, own.getInt(key))));
         }
      }
      this.allyOwner = tag.hasUUID("MahoAllyOwner") ? tag.getUUID("MahoAllyOwner") : null;
      this.entityData.set(ALLY, tag.getBoolean("MahoAlly") ? 1 : 0);
      this.summoner = tag.hasUUID("MahoSummoner") ? tag.getUUID("MahoSummoner") : null;
      this.pushOwnMask();
      this.pushMask();
      this.updateAdaptStage(false);
   }

   public void startSeenByPlayer(ServerPlayer p) {
      super.startSeenByPlayer(p);
      this.bar.addPlayer(p);
   }

   public void stopSeenByPlayer(ServerPlayer p) {
      super.stopSeenByPlayer(p);
      this.bar.removePlayer(p);
   }

   private ServerLevel server() { return (ServerLevel)this.level(); }

   private void fx(int kind, Vec3 p, Vec3 q, float size, int life, long seed) {
      Network.send(this.server(), new Network.Effect(kind, this.getId(), p, q, size, life, seed));
   }

   private void fxSummoner(int kind, int fallbackKind, Vec3 p, float size, long seed) {
      ServerPlayer owner = this.summonerPlayer();
      Network.send(this.server(), new Network.Effect(owner != null ? kind : fallbackKind, owner != null ? owner.getId() : this.getId(), p, Vec3.ZERO, size, 1, seed));
   }

   public int turns(String type) {
      int i = AttackTypes.index(type);
      return i < 0 ? 0 : this.hits[i] / HITS_PER_TURN;
   }

   public int hitsLeft(String type) {
      int i = AttackTypes.index(type);
      return i < 0 ? 0 : Math.max(0, CLEAR_HITS - this.hits[i]);
   }

   public int turnHits(String type) {
      int i = AttackTypes.index(type);
      return i < 0 ? 0 : this.hits[i] % HITS_PER_TURN;
   }

   public int rotations() { return Math.min(CELLS, this.wheelCells()); }

   /** 法轮转格再生（受禁疗影响）。 */
   private void adaptRegen(float ratio, float cap) {
      if (MahoragaAdaptStore.noHeal(this) || this.getPersistentData().getBoolean("SukunaNoHeal")) return;
      float gain = Math.min(cap, this.getMaxHealth() * ratio);
      if (gain > 0.5F && this.getHealth() < this.getMaxHealth()) {
         this.heal(gain);
      }
   }

   private void turn(String type, DamageSource source) {
      int index = AttackTypes.index(type);
      if (index < 0) return;
      long now = this.level().getGameTime();
      if (now - (long)this.lastHit[index] < HIT_GAP) return;
      this.lastHit[index] = (int)now;
      this.hits[index]++;
      this.wheelFlash = 40;
      this.wheelSpin = 40;
      this.pushMask();
      int turned = this.hits[index] / HITS_PER_TURN;
      int within = this.hits[index] % HITS_PER_TURN;
      this.syncWheel(index, Math.min(CELLS, turned));
      boolean done = this.hits[index] >= CLEAR_HITS;
      if (within != 0 && !done) {
         this.announce("\u9b54\u865a\u7f57 \u00b7 " + AttackTypes.name(index) + " \u53d7\u529b " + within + "/6 \u00b7 \u8fd8\u9700 " + this.hitsLeft(type) + " \u6b21\u5b8c\u5168\u9002\u5e94");
      } else {
         this.announce("\u9b54\u865a\u7f57 \u00b7 \u6cd5\u8f6e\u8f6c\u52a8 " + Math.min(CELLS, turned) + "/4 \u00b7 " + AttackTypes.name(index) + (done ? "\uff08\u5df2\u5b8c\u5168\u9002\u5e94\uff0c\u8be5\u7c7b\u4f24\u5bb3\u5f52\u96f6\uff09" : ""));
      }

      this.fx(MahoragaVisuals.WHEEL_ROTATE, this.position().add(0.0D, (double)this.getBbHeight() + 0.4D, 0.0D), Vec3.ZERO, (float)(Math.min(CELLS, turned) * 16 + within), 40, (long)index);
      this.fxSummoner(MahoragaVisuals.WHEEL_BEAT, MahoragaVisuals.WHEEL_ROTATE, this.position(), (float)(Math.min(CELLS, turned) * 16 + within), (long)index);
      if (within == 0 || done) {
         this.adaptRegen(0.015F, this.ally() ? 140.0F : 4500.0F);
         this.pulseCooldown = Math.max(0, this.pulseCooldown - 50);
         this.rest = Math.min(this.rest, 4);
         if (done) this.pulseRequested = true;
         this.fx(MahoragaVisuals.FX_ADAPT_SURGE, this.position().add(0.0D, (double)this.getBbHeight() + 0.45D, 0.0D), Vec3.ZERO, done ? 2.5F : 1.65F, 24, done ? 2L : 1L);
         MahoragaVisuals.banner(this.server(), this.getId(), this.position(), done ? 1 : 0, index, Math.min(CELLS, turned), this.hitsLeft(type), (float)turned);
         this.level().playSound(null, this.blockPosition(), done ? SoundEvents.BEACON_ACTIVATE : SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, done ? 2.2F : 1.3F, done ? 1.55F : 0.85F);
         this.level().playSound(null, this.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, done ? 1.9F : 1.2F, done ? 1.25F : 0.78F);
      }
   }

   private void repel(String type, DamageSource source) {
      int index = AttackTypes.index(type);
      this.level().playSound(null, this.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.7F, 0.72F);
      this.fx(MahoragaVisuals.FX_REPEL_SHIELD, this.position().add(0.0D, this.getBbHeight() * 0.55D, 0.0D), Vec3.ZERO, 2.4F, 14, 0L);
      this.rest = Math.min(this.rest, 3);
      if (this.adaptStage() >= 1 && this.pulseCooldown <= 0) {
         this.pulseRequested = true;
      }
      Entity attacker = source.getEntity();
      if (attacker instanceof LivingEntity le && le != this && this.distanceToSqr(le) <= 20.25D && !this.isFriendlyTo(le)) {
         Vec3 push = le.position().subtract(this.position()).multiply(1.0D, 0.0D, 1.0D);
         if (push.lengthSqr() > 1.0E-4D) {
            push = push.normalize();
            le.push(push.x * 1.15D, 0.38D, push.z * 1.15D);
            le.hurtMarked = true;
         }
      }
      if (attacker instanceof ServerPlayer p) {
         p.displayClientMessage(Component.literal("\u9b54\u865a\u7f57\u5df2\u5b8c\u5168\u9002\u5e94" + AttackTypes.name(index) + "\uff0c\u8be5\u7c7b\u4f24\u5bb3\u5f52\u96f6").setStyle(Style.EMPTY.withColor(16765514)), true);
      }
   }

   public boolean hurt(DamageSource source, float amount) {
      if (!this.level().isClientSide) {
         this.lastCombatTick = this.tickCount;
         ServerPlayer sourceOwner = CombatSettings.caster(source);
         if (sourceOwner != null && !CombatSafety.canAffect(sourceOwner, this)) return false;
         if (this.ritualState() == RITUAL_RUNNING) {
            this.tickRitual();
            if (this.isRemoved()) return false;
            ServerPlayer owner = this.summonerPlayer();
            if (sourceOwner != null && owner != null && sourceOwner != owner && (!CombatSettings.canHit(owner, sourceOwner) || !CombatSettings.canHit(sourceOwner, owner))) {
               this.fail("\u975e\u654c\u5bf9\u73a9\u5bb6\u4ece\u573a\u5916\u534f\u52a9", owner);
            }
         }
         if (this.ally() && this.summonerPlayer() != null) this.shareAdaptation(this.summonerPlayer());
      }

      if (!this.level().isClientSide && this.ally()) {
         Entity src = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
         ServerPlayer attacker = src instanceof ServerPlayer sp ? sp : (src instanceof LivingEntity le ? MaidBridge.progression(le) : null);
         if (attacker != null && MahoragaAdaptStore.friendlyTo(attacker, this)) {
            if (this.ownerFriendlyNotice++ % 40 == 0) {
               attacker.displayClientMessage(Component.literal("\u53cb\u65b9\u9b54\u865a\u7f57\u662f\u4f60\u7684\u4eba\uff1a\u4f60\u7684\u672f\u5f0f\u5bf9\u5b83\u65e0\u6548").setStyle(Style.EMPTY.withColor(10217727)), true);
            }
            return false;
         }
      }

      if (!this.level().isClientSide && amount > 0.0F) {
         String type = AttackTypes.of(source);
         String ownKey = MahoragaAdaptStore.keyOf(source);
         if (this.ally() && ownKey != null) {
            String ownSlot = MahoragaAdaptStore.TAKEN + ownKey;
            int ownHitsCount = this.ownHits.getOrDefault(ownSlot, 0);
            float ownFactor = MahoragaAdaptStore.takenFactor(ownHitsCount);
            if (ownFactor <= 0.0F) {
               this.level().playSound(null, this.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.6F, 0.72F);
               this.fx(MahoragaVisuals.FX_REPEL_SHIELD, this.position().add(0.0D, this.getBbHeight() * 0.55D, 0.0D), Vec3.ZERO, 2.2F, 14, 0L);
               return false;
            }
            if (ownFactor < 1.0F) amount *= ownFactor;
            this.turnOwn(ownSlot);
         }
         if (this.adapted(type)) {
            this.repel(type, source);
            return false;
         }
         this.turn(type, source);
      }

      return super.hurt(source, amount);
   }

   public boolean forceDamage(DamageSource source, float amount) {
      if (!this.level().isClientSide) {
         this.lastCombatTick = this.tickCount;
         ServerPlayer owner = CombatSettings.caster(source);
         if (owner != null && !CombatSafety.canAffect(owner, this)) return false;
         if (this.ritualState() == RITUAL_RUNNING) {
            this.tickRitual();
            if (this.isRemoved()) return false;
         }
      }
      return super.hurt(source, amount);
   }

   private void announce(String text) {
      if (!this.level().isClientSide) {
         for (ServerPlayer p : this.server().getServer().getPlayerList().getPlayers()) {
            if (p.level() == this.level() && p.distanceToSqr(this) <= 65536.0D) {
               p.displayClientMessage(Component.literal(text), true);
            }
         }
      }
   }

   public void setAllyMode(UUID owner, boolean ally) {
      this.allyOwner = ally ? owner : null;
      this.entityData.set(ALLY, ally ? 1 : 0);
      if (ally) {
         this.summoner = owner;
         this.entityData.set(RITUAL, 0);
      }
      this.setPersistenceRequired();
      this.updateAdaptStage(false);
   }

   public boolean ally() { return this.entityData.get(ALLY) != 0; }
   public boolean isAllyOf(UUID owner) { return this.ally() && this.allyOwner != null && this.allyOwner.equals(owner); }
   public UUID allyOwner() { return this.allyOwner; }

   private boolean allyTarget(LivingEntity target) {
      if (!MahoragaRules.valid(this, target)) {
         return false;
      } else if (target instanceof ServerPlayer p) {
         if (this.allyOwner != null && this.allyOwner.equals(p.getUUID())) {
            return false;
         } else {
            LivingEntity last = p.getLastHurtByMob();
            return last != null && this.allyOwner != null && this.allyOwner.equals(last.getUUID());
         }
      } else {
         if (target instanceof Mob mob) {
            LivingEntity mt = mob.getTarget();
            if (mt != null && this.allyOwner != null && this.allyOwner.equals(mt.getUUID())) return true;
            ServerPlayer owner = this.summonerPlayer();
            if (owner != null && owner.getLastHurtMob() == mob) return true;
            if (mob.getLastHurtByMob() != null && this.allyOwner != null && this.allyOwner.equals(mob.getLastHurtByMob().getUUID())) return true;
         }
         return false;
      }
   }

   public void resizeAllyHealth() {
      AttributeInstance attr = this.getAttribute(Attributes.MAX_HEALTH);
      if (attr != null) {
         attr.setBaseValue(ALLY_HEALTH);
         this.setHealth((float)ALLY_HEALTH);
      }
   }

   public void emerge() {
      this.setAction(ACT_EMERGE);
      this.rest = 36;
   }

   public void clearRitual() { this.entityData.set(RITUAL, 0); }

   public void resetAdaptation() {
      java.util.Arrays.fill(this.hits, 0);
      java.util.Arrays.fill(this.lastHit, 0);
      this.ownHits.clear();
      this.entityData.set(IMMUNE, 0);
      this.entityData.set(OWN_MASK, 0);
      this.entityData.set(WHEEL, -1);
      this.entityData.set(CELL, 0);
      this.entityData.set(STAGE, 0);
      this.wheelSpin = this.wheelFlash = 0;
   }

   public void shareAdaptation(ServerPlayer owner) {
      if (!this.isAllyOf(owner.getUUID())) return;
      MahoragaAdaptStore.merge(owner, this.ownHits);
      this.importAdaptation(owner);
   }

   public void importAdaptation(ServerPlayer owner) {
      Map<String, Integer> snapshot = curseAdapt(owner);
      if (this.ownHits.equals(snapshot)) {
         this.updateAdaptStage(false);
         return;
      }
      this.ownHits.clear();
      for (Map.Entry<String, Integer> e : snapshot.entrySet()) {
         String slot = normalizeSlot(e.getKey());
         int h = Math.max(0, Math.min(MahoragaAdaptStore.IMMUNE, e.getValue()));
         if (slot != null && h > 0) this.ownHits.put(slot, h);
      }
      this.pushOwnMask();
      this.syncWheelOwn();
      this.updateAdaptStage(false);
   }

   private static String normalizeSlot(String key) {
      if (key == null || key.isEmpty()) return null;
      return key.indexOf('/') >= 0 ? key : MahoragaAdaptStore.TAKEN + key;
   }

   private static Map<String, Integer> curseAdapt(ServerPlayer owner) {
      CompoundTag tag = Curse.data(owner).getCompound("MahoAdapted");
      Map<String, Integer> out = new LinkedHashMap<>();
      for (String key : tag.getAllKeys()) out.put(key, tag.getInt(key));
      return out;
   }

   public int ownMask() { return this.entityData.get(OWN_MASK); }

   private void pushOwnMask() {
      int mask = 0;
      int bit = 0;
      for (Map.Entry<String, Integer> e : this.ownHits.entrySet()) {
         int threshold = e.getKey().startsWith(MahoragaAdaptStore.TAKEN) ? MahoragaAdaptStore.IMMUNE : MahoragaAdaptStore.CLEAR;
         if (e.getValue() >= threshold && bit < OWN_MASK_BITS) mask |= 1 << bit;
         ++bit;
      }
      this.entityData.set(OWN_MASK, mask);
   }

   private void syncWheelOwn() {
      this.fxSummoner(MahoragaVisuals.WHEEL_BEAT, MahoragaVisuals.WHEEL_ROTATE, this.position(), (float)(Math.min(CELLS, Integer.bitCount(this.ownMask())) * 16), (long)Math.max(0, this.wheelType()));
   }

   private void turnOwn(String slot) {
      if (slot == null) return;
      int h = this.ownHits.getOrDefault(slot, 0);
      if (h >= MahoragaAdaptStore.IMMUNE) return;
      int next = h + 1;
      this.ownHits.put(slot, next);
      ServerPlayer owner = this.summonerPlayer();
      if (this.ally() && owner != null) MahoragaAdaptStore.merge(owner, this.ownHits);
      this.pushOwnMask();
      this.syncWheelOwn();
      this.updateAdaptStage(true);
      if (next == (slot.startsWith(MahoragaAdaptStore.TAKEN) ? MahoragaAdaptStore.IMMUNE : OWN_CLEAR)) {
         this.adaptRegen(0.08F, 240.0F);
         this.fx(MahoragaVisuals.FX_ADAPT_SURGE, this.position().add(0.0D, this.getBbHeight() + 0.45D, 0.0D), Vec3.ZERO, 2.2F, 22, 2L);
         this.announce("\u9b54\u865a\u7f57 \u00b7 \u5df2\u5b8c\u5168\u9002\u5e94" + ownLabel(slot) + (slot.startsWith(MahoragaAdaptStore.TAKEN) ? "\uff1a\u8be5\u6765\u6e90\u4f24\u5bb3\u514d\u75ab" : "\uff1a\u5bf9\u5176\u771f\u4f24\u7ffb\u500d\u5e76\u7981\u759720\u79d2"));
         this.level().playSound(null, this.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2.0F, 1.3F);
      }
   }

   private void turnOwnByAttack(LivingEntity victim) {
      if (victim == null) return;
      ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
      if (id != null) this.turnOwn(MahoragaAdaptStore.DEALT + id);
   }

   private static String ownLabel(String key) {
      String bare = key == null ? "" : (key.indexOf('/') >= 0 ? key.substring(key.indexOf('/') + 1) : key);
      if ("technique:blood".equals(bare)) return "\u300c\u8840\u6db2\u300d";
      if ("technique:ten_shadows".equals(bare)) return "\u300c\u5341\u5f71\u300d";
      if ("env".equals(bare)) return "\u5176\u4ed6\u4f24\u5bb3";
      try {
         EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(bare));
         if (type != null) return "\u300c" + type.getDescription().getString() + "\u300d";
      } catch (RuntimeException ignored) {}
      return "\u300c" + bare + "\u300d";
   }

   public void beginRitual(ServerPlayer owner) {
      this.summoner = owner.getUUID();
      this.ritualStart = this.level().getGameTime();
      this.entityData.set(RITUAL, RITUAL_RUNNING);
      this.setAction(ACT_EMERGE);
      this.rest = 40;
      this.level().playSound(null, this.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.6F);
      this.announce("\u8c03\u670d\u4eea\u5f0f\u5f00\u59cb\uff1a64\u683c\u5185\u4e0d\u5f97\u6709\u5973\u4ec6\u3001\u53cb\u65b9\u6216\u672a\u4e0e\u53ec\u5524\u8005\u4ea4\u6218\u7684\u751f\u7269\uff1b\u53ea\u80fd\u7531\u53ec\u5524\u8005\u5b8c\u6210\u8c03\u670d\uff0c\u9003\u51fa500\u683c\u3001\u6b7b\u4ea1\u3001\u79bb\u7ebf\u6216\u6362\u7ef4\u5ea6\u5224\u5931\u8d25\u3002\u53ef\u91cd\u65b0\u6311\u6218\u3002");
      this.tickRitual();
   }

   private List<LivingEntity> intruders() {
      List<LivingEntity> found = new ArrayList<>();
      ServerPlayer owner = this.summonerPlayer();
      for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(CLEAR_RANGE), ex -> ex != this && ex.isAlive() && !ex.isSpectator())) {
         if (e == owner || !MahoragaRitualRules.participant(this.distanceToSqr(e))) continue;
         boolean mutual = owner != null && e instanceof ServerPlayer other && CombatSettings.canHit(owner, other) && CombatSettings.canHit(other, owner);
         boolean attacking = owner != null && e instanceof Mob mob && mob.getTarget() == owner && CombatSettings.canHit(owner, e);
         if (MahoragaRitualRules.intruder(MaidBridge.isMaid(e), e instanceof Player, mutual, attacking)) found.add(e);
      }
      return found;
   }

   public void fail(String reason, ServerPlayer owner) {
      if (this.ritualState() != RITUAL_FAILED && this.ritualState() != RITUAL_DONE) {
         this.entityData.set(RITUAL, RITUAL_FAILED);
         Component text = Component.literal("\u8c03\u4f0f\u4eea\u5f0f\u5931\u8d25\uff1a" + reason);
         if (owner != null) owner.displayClientMessage(text, false);
         else this.announce("\u8c03\u4f0f\u4eea\u5f0f\u5931\u8d25\uff1a" + reason);
      }
   }

   private void succeed(ServerPlayer killer) {
      if (this.ritualState() != RITUAL_DONE) {
         this.entityData.set(RITUAL, RITUAL_DONE);
         ServerPlayer ritualOwner = this.summonerPlayer();
         if (ritualOwner != null) TenShadows.tame(ritualOwner);
         this.announce("\u8c03\u4f0f\u6210\u529f\uff1a\u516b\u63e1\u5251\u5f02\u6212\u795e\u5c06\u00b7\u9b54\u865a\u7f57\u5df2\u88ab\u964d\u4f0f\u3002");
         if (killer != null) {
            killer.displayClientMessage(Component.literal("\u8c03\u4f0f\u6210\u529f\u3002").setStyle(Style.EMPTY.withColor(16765514)), false);
         }
      }
   }

   private ServerPlayer summonerPlayer() {
      return this.summoner == null ? null : this.server().getServer().getPlayerList().getPlayer(this.summoner);
   }

   private void tickRitual() {
      if (this.ritualState() != RITUAL_RUNNING) return;
      ServerPlayer owner = this.summonerPlayer();
      if (MahoragaRitualRules.escaped(owner != null && !owner.hasDisconnected(), owner != null && owner.isAlive(), owner != null && owner.level() == this.level(), owner == null ? Double.POSITIVE_INFINITY : this.distanceToSqr(owner))) {
         this.fail("\u53ec\u5524\u8005\u6b7b\u4ea1\u3001\u79bb\u7ebf\u3001\u6362\u7ef4\u5ea6\u6216\u79bb\u5f00500\u683c\u6311\u6218\u8303\u56f4", owner);
         this.discard();
         return;
      }
      List<LivingEntity> outsiders = this.intruders();
      if (!outsiders.isEmpty()) this.fail("64\u683c\u5185\u6709\u975e\u654c\u5bf9\u53c2\u4e0e\u8005\uff1a" + outsiders.get(0).getName().getString(), owner);
   }

   public boolean canAttack(LivingEntity target) {
      return this.ally() ? this.allyTarget(target) : MahoragaRules.valid(this, target);
   }

   public boolean removeWhenFarAway(double distance) { return false; }

   protected void customServerAiStep() {
      if (this.level().isClientSide) return;
      long now = this.level().getGameTime();
      int stage = this.adaptStage();
      String stageLabel = stage >= 2 ? " \u00b7 \u4e8c\u9636\u6f14\u5316" : (stage == 1 ? " \u00b7 \u4e00\u9636\u6f14\u5316" : "");
      this.bar.setName(Component.literal(
         (this.ally() ? "\u53cb\u65b9 \u00b7 " : "")
            + "\u516b\u63e1\u5251\u5f02\u6212\u795e\u5c06\u00b7\u9b54\u865a\u7f57 \u00b7 "
            + (int)this.getHealth() + " / " + (int)this.getMaxHealth()
            + " \u00b7 \u9002\u5e94\u62db\u5f0f " + Integer.bitCount(this.immuneMask()) + "/" + AttackTypes.SLOTS
            + stageLabel
            + (this.ritualState() == RITUAL_RUNNING ? " \u00b7 \u8c03\u4f0f\u4eea\u5f0f" : (this.ritualState() == RITUAL_FAILED ? " \u00b7 \u4eea\u5f0f\u5931\u8d25" : ""))
      ));
      this.bar.setProgress(Math.max(0.0F, Math.min(1.0F, this.getHealth() / this.getMaxHealth())));
      this.bar.setColor(stage >= 2 ? BossBarColor.WHITE : BossBarColor.YELLOW);

      if (this.ally() && now % 20L == 0L && this.summonerPlayer() != null) {
         this.shareAdaptation(this.summonerPlayer());
      }
      if (this.ally() && now % 20L == 0L && this.tickCount - this.lastCombatTick > 100) {
         this.adaptRegen(0.02F, 60.0F);
      }
      if (!this.ally()) {
         this.tickRitual();
      }
      if (now % 20L == 0L) {
         this.fxSummoner(MahoragaVisuals.WHEEL_BEAT, MahoragaVisuals.WHEEL_ROTATE, this.position(), (float)(Math.min(CELLS, this.wheelCells()) * 16), (long)Math.max(0, this.wheelType()));
      }

      if (this.wheelFlash > 0) --this.wheelFlash;
      if (this.wheelSpin > 0) --this.wheelSpin;
      if (this.leapCooldown > 0) --this.leapCooldown;
      if (this.rushCooldown > 0) --this.rushCooldown;
      if (this.waveCooldown > 0) --this.waveCooldown;
      if (this.pulseCooldown > 0) --this.pulseCooldown;
      if (this.barrageCooldown > 0) --this.barrageCooldown;
      if (this.worldSlashCooldown > 0) --this.worldSlashCooldown;

      if (this.actionAge() > 0 || this.action() != ACT_NONE) {
         this.entityData.set(AGE, this.actionAge() + 1);
      }

      if (this.action() != ACT_NONE && this.action() != ACT_WHEEL) {
         this.tickAction();
         if (this.actionAge() >= this.actionLength()) {
            this.setAction(ACT_NONE);
            int baseRest = stage >= 2 ? 7 : (stage == 1 ? 9 : 11);
            this.rest = this.comboStreak > 0 ? Math.max(4, baseRest - 4) : baseRest;
            this.comboStreak = Math.max(0, this.comboStreak - 1);
         }
         if (this.action() != ACT_LEAP && this.action() != ACT_RUSH_COMBO) {
            this.getNavigation().stop();
         }
      } else {
         LivingEntity target = this.pickTarget();
         this.setTarget(target);
         if (target == null) {
            this.followOwner();
         } else {
            this.lastCombatTick = this.tickCount;
            this.getLookControl().setLookAt(target, 60.0F, 60.0F);
            double distance = this.distanceTo(target);
            double dy = target.getY() - this.getY();
            if (this.rest > 0) {
               --this.rest;
               if (distance < 28.0D) {
                  this.getNavigation().moveTo(target, distance > 10.0D ? 1.32D : 1.15D);
               }
            } else {
               this.chooseAndStartAction(target, distance, dy, stage);
            }
         }
      }
   }

   /** 智能选招：综合距离、高度差、周围围攻数与适应演化阶段。 */
   private void chooseAndStartAction(LivingEntity target, double distance, double dy, int stage) {
      // 1. 适应反击 / 破围：法轮·适应震荡波（1阶适应解锁）
      if (stage >= 1 && this.pulseCooldown <= 0) {
         int nearbyEnemies = this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(6.5D),
            e -> MahoragaRules.valid(this, e) && !this.isFriendlyTo(e)).size();
         if (this.pulseRequested || nearbyEnemies >= 2 || (distance <= 5.0D && this.getRandom().nextFloat() < 0.22F)) {
            this.pulseRequested = false;
            this.pulseCooldown = 160;
            this.faceAt(target);
            this.setAction(ACT_WHEEL_PULSE);
            return;
         }
      }

      // 2. 终极演化杀招：适应·断界裂斩（2阶适应解锁，中远距或血量压力时高权重）
      if (stage >= 2 && this.worldSlashCooldown <= 0 && distance >= 4.5D && distance <= 30.0D && this.hasLineOfSight(target)) {
         if (this.getRandom().nextFloat() < (distance > 8.0D ? 0.45F : 0.25F)) {
            this.worldSlashCooldown = 280;
            this.faceAt(target);
            this.setAction(ACT_WORLD_SLASH);
            return;
         }
      }

      // 3. 中远距离压制 / 防风筝 / 对空应对
      if (distance > 6.5D || dy > 3.0D) {
         if (stage >= 2 && this.barrageCooldown <= 0 && distance <= 26.0D && this.hasLineOfSight(target) && this.getRandom().nextFloat() < 0.42F) {
            this.barrageCooldown = 180;
            this.faceAt(target);
            this.setAction(ACT_BARRAGE);
            return;
         }
         if (stage >= 1 && this.waveCooldown <= 0 && distance <= 28.0D && this.hasLineOfSight(target) && (dy > 2.5D || this.getRandom().nextFloat() < 0.55F)) {
            this.waveCooldown = 100;
            this.faceAt(target);
            this.setAction(ACT_SWORD_WAVE);
            return;
         }
         if (distance >= 5.5D && distance <= 14.0D && Math.abs(dy) <= 3.5D && this.rushCooldown <= 0) {
            this.rushCooldown = 110;
            this.faceAt(target);
            this.setAction(ACT_RUSH_COMBO);
            return;
         }
         if (distance >= 8.0D && distance <= 28.0D && this.leapCooldown <= 0) {
            this.leapCooldown = 115;
            this.faceAt(target);
            this.setAction(ACT_LEAP);
            return;
         }
         this.getNavigation().moveTo(target, distance > 12.0D ? 1.42D : 1.18D);
         return;
      }

      // 4. 近身肉搏（<= 6.5 格）
      if (distance > 4.6D && this.rushCooldown <= 0 && this.getRandom().nextFloat() < 0.48F) {
         this.rushCooldown = 110;
         this.faceAt(target);
         this.setAction(ACT_RUSH_COMBO);
         return;
      }
      if (distance <= 4.8D) {
         this.attack(target);
      } else {
         this.getNavigation().moveTo(target, 1.25D);
      }
   }

   private void followOwner() {
      if (!this.ally()) return;
      ServerPlayer owner = this.summonerPlayer();
      if (owner == null || owner.level() != this.level()) return;
      double d = this.distanceTo(owner);
      if (d > 32.0D) {
         Vec3 behind = owner.position().subtract(owner.getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize().scale(2.5D));
         if (this.server().noCollision(this, this.getBoundingBox().move(behind.subtract(this.position())))) {
            this.fx(MahoragaVisuals.FX_RUSH_TRAIL, this.position().add(0.0D, 1.8D, 0.0D), behind.add(0.0D, 1.8D, 0.0D), 1.4F, 12, 0L);
            this.teleportTo(behind.x, behind.y, behind.z);
         }
      } else if (d > 7.5D) {
         this.getNavigation().moveTo(owner, 1.32D);
      } else if (d < 3.0D) {
         this.getNavigation().stop();
      }
   }

   private LivingEntity pickAllyTarget() {
      ServerPlayer owner = this.summonerPlayer();
      if (owner == null || owner.level() != this.level()) return null;
      LivingEntity safe = CombatSafety.summonTarget(owner, this, 36);
      if (safe != null && this.allyFilter(safe)) return safe;
      LivingEntity attacker = owner.getLastHurtByMob();
      if (owner.tickCount - owner.getLastHurtByMobTimestamp() < 200 && this.allyFilter(attacker)) return attacker;
      LivingEntity victim = owner.getLastHurtMob();
      if (owner.tickCount - owner.getLastHurtMobTimestamp() < 200 && this.allyFilter(victim)) return victim;
      List<LivingEntity> nearby = this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(36.0D), this::allyFilter);
      LivingEntity threat = nearby.stream().filter(e -> e instanceof Mob m && m.getTarget() == owner).min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
      if (threat != null) return threat;
      LivingEntity current = this.getTarget();
      if (this.allyFilter(current)) return current;
      return nearby.stream().filter(e -> e instanceof Enemy).min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
   }

   private boolean allyFilter(LivingEntity e) {
      return MahoragaRules.valid(this, e) && !this.isFriendlyTo(e) && MaidBridge.progression(e) != this.summonerPlayer();
   }

   private LivingEntity pickTarget() {
      if (!this.ally() && this.getPersistentData().hasUUID("MegumiHunt")) {
         LivingEntity execution = this.getTarget();
         if (execution instanceof MegumiEntity megumi && !megumi.downed()) return execution;
         ServerPlayer hunter = this.server().getServer().getPlayerList().getPlayer(this.getPersistentData().getUUID("MegumiHunt"));
         if (hunter != null && hunter.isAlive() && hunter.level() == this.level()) return hunter;
      }
      if (this.ally()) return this.pickAllyTarget();
      ServerPlayer owner = this.summonerPlayer();
      if (this.ritualState() == RITUAL_FAILED) {
         List<LivingEntity> outsiders = this.intruders();
         if (!outsiders.isEmpty()) return outsiders.get(0);
      }
      if (owner != null && owner.level() == this.level() && owner.isAlive() && !owner.isSpectator() && this.ritualState() == RITUAL_RUNNING) {
         return owner;
      }
      LivingEntity best = this.getTarget();
      if (best == null || !MahoragaRules.valid(this, best) || this.distanceToSqr(best) > 65536.0D) {
         best = this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(48.0D),
            e -> MahoragaRules.valid(this, e) && this.hasLineOfSight(e)).stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
      }
      if (best == null && owner != null && owner.level() == this.level() && owner.isAlive()) best = owner;
      return best;
   }

   private void faceAt(LivingEntity target) {
      Vec3 d = target.getEyePosition().subtract(this.getEyePosition());
      this.setYRot((float)Math.toDegrees(Math.atan2(-d.x, d.z)));
      this.setXRot((float)(-Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))));
      this.yBodyRot = this.getYRot();
      this.yHeadRot = this.getYRot();
   }

   private Vec3 aimDir(LivingEntity target) {
      if (target != null) {
         Vec3 d = target.getBoundingBox().getCenter().subtract(this.getEyePosition());
         if (d.lengthSqr() > 1.0E-4D) return d.normalize();
      }
      Vec3 look = this.getLookAngle();
      return look.lengthSqr() > 1.0E-4D ? look.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
   }

   private int actionLength() {
      return switch (this.action()) {
         case ACT_EMERGE -> 60;
         case ACT_CLEAVE, ACT_SWEEP, ACT_SLAM, ACT_THRUST -> 24;
         case ACT_LEAP -> 36;
         case ACT_RUSH_COMBO -> 28;
         case ACT_SWORD_WAVE -> 25;
         case ACT_WHEEL_PULSE -> 27;
         case ACT_BARRAGE -> 33;
         case ACT_WORLD_SLASH -> 37;
         default -> 20;
      };
   }

   /** 近战出厂基础招式轮换（避免连续重复同一招，提升观感与连贯性）。 */
   private void attack(LivingEntity target) {
      this.faceAt(target);
      int[] pool = new int[]{ACT_CLEAVE, ACT_THRUST, ACT_SWEEP, ACT_SLAM};
      int pick = pool[this.getRandom().nextInt(pool.length)];
      if (pick == this.lastAction) {
         pick = pool[(this.getRandom().nextInt(pool.length - 1) + 1) % pool.length];
      }
      this.setAction(pick);
   }

   private void stepForward(LivingEntity target, double speed) {
      Vec3 dir = target != null
         ? target.position().subtract(this.position()).multiply(1.0D, 0.0D, 1.0D)
         : this.getLookAngle().multiply(1.0D, 0.0D, 1.0D);
      if (dir.lengthSqr() > 1.0E-4D) {
         dir = dir.normalize().scale(speed);
         this.setDeltaMovement(dir.x, this.getDeltaMovement().y, dir.z);
         this.hurtMarked = true;
      }
   }

   /** 穿透线扫斩击（正能量剑气 / 连环斩雨 / 断界裂斩共用）。 */
   private void fireLineSlash(Vec3 origin, Vec3 dir, double range, double width, float damageScale, float knock, float armorPierceRatio, boolean positiveBlade, boolean breakBlocks, int fxKind, long seed) {
      Vec3 nDir = dir.lengthSqr() > 1.0E-4D ? dir.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
      Vec3 end = origin.add(nDir.scale(range));
      AABB box = new AABB(origin, end).inflate(width + 1.0D);
      for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
         Vec3 rel = e.getBoundingBox().getCenter().subtract(origin);
         double along = rel.dot(nDir);
         if (along < -0.5D || along > range + 1.0D) continue;
         Vec3 closest = origin.add(nDir.scale(Math.max(0.0D, Math.min(range, along))));
         double perpSq = e.getBoundingBox().getCenter().distanceToSqr(closest);
         double hitR = width + e.getBbWidth() * 0.55D;
         if (perpSq <= hitR * hitR) {
            this.hitTarget(e, damageScale, knock, positiveBlade, armorPierceRatio);
         }
      }
      if (breakBlocks) {
         ServerPlayer breaker = this.summonerPlayer();
         if (breaker != null && SkillDestruction.enabled(this.server())) {
            SkillDestruction.line(breaker, origin, end, 1.35D);
         }
      }
      this.fx(fxKind, origin, end, (float)width, fxKind == MahoragaVisuals.FX_WORLD_SLASH ? 24 : 16, seed);
   }

   private void tickAction() {
      int act = this.action();
      int age = this.actionAge();
      LivingEntity target = this.pickTarget();

      switch (act) {
         case ACT_CLEAVE -> {
            if (age <= 9 && target != null) this.faceAt(target);
            if (age == 9) this.stepForward(target, 0.42D);
            if (age == 12) {
               Vec3 dir = this.aimDir(target);
               Vec3 center = this.position().add(0.0D, 1.9D, 0.0D).add(dir.scale(1.6D));
               this.fx(MahoragaVisuals.FX_SLASH_ARC, center, dir, 3.6F, 12, 0L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.8F, 0.72F);
               boolean hit = false;
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(5.2D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  Vec3 toE = e.position().subtract(this.position()).multiply(1.0D, 0.0D, 1.0D);
                  if (toE.lengthSqr() < 1.0E-4D || toE.normalize().dot(dir.multiply(1.0D, 0.0D, 1.0D).normalize()) > 0.2D) {
                     this.hitTarget(e, 1.05F, 0.65F, true, 0.0F);
                     hit = true;
                  }
               }
               if (hit && this.getRandom().nextFloat() < 0.35F) this.comboStreak = 1;
            }
         }
         case ACT_THRUST -> {
            if (age <= 7 && target != null) this.faceAt(target);
            if (age == 8) this.stepForward(target, 0.78D);
            if (age == 10) {
               Vec3 dir = this.aimDir(target);
               Vec3 start = this.position().add(0.0D, 1.85D, 0.0D);
               this.fx(MahoragaVisuals.FX_THRUST_CONE, start, dir, 6.2F, 12, 0L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.TRIDENT_THROW, SoundSource.HOSTILE, 1.9F, 0.85F);
               boolean hit = false;
               Vec3 end = start.add(dir.scale(6.2D));
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1.8D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  this.hitTarget(e, 1.0F, 0.75F, true, 0.15F);
                  hit = true;
               }
               if (hit && this.getRandom().nextFloat() < 0.35F) this.comboStreak = 1;
            }
         }
         case ACT_SWEEP -> {
            if (age <= 8 && target != null) this.faceAt(target);
            if (age == 11) {
               Vec3 dir = this.aimDir(target);
               this.fx(MahoragaVisuals.FX_SLASH_ARC, this.position().add(0.0D, 1.75D, 0.0D), dir, 6.4F, 14, 1L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0F, 0.58F);
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(6.5D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  this.hitTarget(e, 0.85F, 0.75F, true, 0.0F);
               }
            }
         }
         case ACT_SLAM -> {
            if (age <= 9 && target != null) this.faceAt(target);
            if (age == 12) {
               this.fx(MahoragaVisuals.FX_SLAM_WAVE, this.position(), Vec3.ZERO, 8.5F, 18, 0L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.4F, 0.62F);
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(8.5D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  this.hitTarget(e, 1.15F, 1.15F, false, 0.0F);
               }
            }
         }
         case ACT_LEAP -> {
            if (age <= 6 && target != null) this.faceAt(target);
            if (age == 7) {
               Vec3 to = target != null ? target.position() : this.position().add(this.getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize().scale(12.0D));
               Vec3 delta = to.subtract(this.position());
               double horiz = Math.max(4.0D, Math.min(24.0D, delta.horizontalDistance()));
               Vec3 hDir = delta.multiply(1.0D, 0.0D, 1.0D);
               hDir = hDir.lengthSqr() > 1.0E-4D ? hDir.normalize() : this.getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize();
               double vy = Math.max(0.95D, Math.min(1.55D, 0.85D + Math.max(0.0D, delta.y) * 0.09D));
               double vx = hDir.x * (horiz * 0.115D);
               double vz = hDir.z * (horiz * 0.115D);
               this.setDeltaMovement(vx, vy, vz);
               this.hurtMarked = true;
               this.entityData.set(LEAP_AIR, 1);
               this.fx(MahoragaVisuals.FX_LEAP_TAKEOFF, this.position(), hDir, 4.5F, 14, 0L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.8F, 0.78F);
            }
            if (age > 11 && !this.leapSlammed) {
               this.fallDistance = 0.0F;
               if (this.onGround() || age >= 28) {
                  this.leapSlammed = true;
                  this.entityData.set(LEAP_AIR, 0);
                  this.fx(MahoragaVisuals.FX_SLAM_WAVE, this.position(), Vec3.ZERO, 7.8F, 18, 1L);
                  this.level().playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.5F, 0.56F);
                  for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(7.8D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                     this.hitTarget(e, 1.15F, 1.1F, false, 0.0F);
                  }
                  if (target != null) this.faceAt(target);
                  this.entityData.set(AGE, this.actionLength() - 4);
               }
            }
         }
         case ACT_RUSH_COMBO -> {
            if (age <= 16 && target != null) this.faceAt(target);
            if (age == 4) {
               Vec3 from = this.position().add(0.0D, 1.6D, 0.0D);
               this.stepForward(target, 1.55D);
               Vec3 to = target != null ? target.position().add(0.0D, 1.6D, 0.0D) : from.add(this.getLookAngle().scale(6.0D));
               this.fx(MahoragaVisuals.FX_RUSH_TRAIL, from, to, 1.6F, 14, 0L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.4F, 0.65F);
            }
            if (age == 10) {
               Vec3 dir = this.aimDir(target);
               this.fx(MahoragaVisuals.FX_SLASH_ARC, this.position().add(0.0D, 1.85D, 0.0D).add(dir.scale(1.4D)), dir, 5.2F, 12, 2L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.8F, 0.85F);
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(5.5D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  this.hitTarget(e, 0.75F, 0.35F, false, 0.0F);
               }
            }
            if (age == 16) this.stepForward(target, 0.65D);
            if (age == 19) {
               Vec3 dir = this.aimDir(target);
               this.fx(MahoragaVisuals.FX_SLASH_ARC, this.position().add(0.0D, 1.95D, 0.0D).add(dir.scale(1.8D)), dir, 5.8F, 14, 3L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 2.0F, 0.68F);
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(6.0D), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  this.hitTarget(e, 1.15F, 0.95F, true, 0.1F);
               }
            }
         }
         case ACT_SWORD_WAVE -> {
            if (age <= 10 && target != null) {
               this.faceAt(target);
               this.lockedAim = this.aimDir(target);
            }
            if (age == 13) {
               Vec3 dir = this.lockedAim.lengthSqr() > 1.0E-4D ? this.lockedAim : this.aimDir(target);
               Vec3 start = this.position().add(0.0D, 2.0D, 0.0D).add(dir.scale(1.4D));
               this.level().playSound(null, this.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.7F, 1.25F);
               this.fireLineSlash(start, dir, 28.0D, 2.4D, 1.2F, 0.85F, 0.15F, true, false, MahoragaVisuals.FX_SWORD_WAVE, 0L);
            }
         }
         case ACT_WHEEL_PULSE -> {
            if (age == 5) {
               this.level().playSound(null, this.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.0F, 0.72F);
            }
            if (age == 13) {
               double rad = 10.5D;
               this.fx(MahoragaVisuals.FX_WHEEL_PULSE, this.position().add(0.0D, 1.6D, 0.0D), Vec3.ZERO, (float)rad, 22, (long)this.adaptStage());
               this.level().playSound(null, this.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.4F, 0.68F);
               for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(rad), cand -> MahoragaRules.valid(this, cand) && !this.isFriendlyTo(cand))) {
                  this.hitTarget(e, 0.95F, 1.45F, false, 0.1F);
               }
               // 震碎周围所有敌方投射物弹幕
               for (Projectile proj : this.level().getEntitiesOfClass(Projectile.class, this.getBoundingBox().inflate(rad))) {
                  if (proj.getOwner() != this) proj.discard();
               }
               this.adaptRegen(0.025F, this.ally() ? 220.0F : 7000.0F);
            }
         }
         case ACT_BARRAGE -> {
            if (target != null && (age <= 8 || (age >= 12 && age <= 16) || (age >= 20 && age <= 24))) {
               this.faceAt(target);
               this.lockedAim = this.aimDir(target);
            }
            if (age == 9 || age == 17 || age == 25) {
               Vec3 dir = this.lockedAim.lengthSqr() > 1.0E-4D ? this.lockedAim : this.aimDir(target);
               Vec3 start = this.position().add(0.0D, 2.05D, 0.0D).add(dir.scale(1.4D));
               boolean finalHit = (age == 25);
               long tilt = age == 9 ? 1L : (age == 17 ? 2L : 3L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.0F, finalHit ? 0.55F : 1.05F);
               this.fireLineSlash(start, dir, finalHit ? 30.0D : 24.0D, finalHit ? 3.1D : 2.2D, finalHit ? 1.25F : 0.85F, finalHit ? 1.05F : 0.55F, finalHit ? 0.25F : 0.1F, true, false, MahoragaVisuals.FX_SWORD_WAVE, tilt);
            }
         }
         case ACT_WORLD_SLASH -> {
            if (age == 2) {
               Vec3 dir = this.aimDir(target);
               this.lockedAim = dir;
               this.fx(MahoragaVisuals.FX_WORLD_CHARGE, this.position().add(0.0D, 2.6D, 0.0D), dir, 4.2F, 21, 0L);
               this.level().playSound(null, this.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2.5F, 1.85F);
               this.level().playSound(null, this.blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 1.8F, 1.35F);
            }
            // 前 18 tick 持续微调瞄准；19..22 tick 锁定方向留出闪避窗口
            if (age > 2 && age <= 18 && target != null) {
               this.faceAt(target);
               this.lockedAim = this.aimDir(target);
            }
            if (age == 23) {
               Vec3 dir = this.lockedAim.lengthSqr() > 1.0E-4D ? this.lockedAim : this.aimDir(target);
               Vec3 start = this.position().add(0.0D, 2.1D, 0.0D).add(dir.scale(1.5D));
               this.level().playSound(null, this.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3.0F, 0.52F);
               this.level().playSound(null, this.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 2.6F, 0.72F);
               this.fireLineSlash(start, dir, 32.0D, 3.2D, 1.85F, 1.35F, 0.40F, true, true, MahoragaVisuals.FX_WORLD_SLASH, 0L);
            }
         }
         default -> {}
      }
   }

   private boolean isFriendlyTo(LivingEntity target) {
      if (!this.ally()) return false;
      ServerPlayer owner = this.summonerPlayer();
      if (owner == null) return false;
      if (target.getUUID().equals(owner.getUUID())) return true;
      if (target == MaidBridge.body(owner)) return true;
      if (MaidBridge.progression(target) == owner) return true;
      if (target instanceof MahoragaEntity m && m.ally()) return true;
      return ShadowSystem.friendly(owner, target) || !CombatSettings.canHit(owner, target) || MahoragaAdaptStore.friendlyTo(owner, target);
   }

   private void hitTarget(LivingEntity target, float scale, float knock) {
      this.hitTarget(target, scale, knock, true, 0.0F);
   }

   private void hitTarget(LivingEntity target, float scale, float knock, boolean positiveBlade, float armorPierceRatio) {
      if (target == null || !MahoragaRules.valid(this, target) || this.isFriendlyTo(target)) return;
      ServerPlayer owner = this.ally() ? this.summonerPlayer() : null;
      if (this.ally() && (owner == null || !CombatSafety.canAffect(owner, target))) return;
      if (owner != null) this.shareAdaptation(owner);

      // 退魔之剑正能量特性：破盾 + 对亡灵/非玩家敌对生物（咒灵系）附加 +35% 正能量特攻
      float positiveMult = 1.0F;
      if (positiveBlade) {
         if (target instanceof Player p && p.isBlocking()) {
            p.disableShield(true);
            this.level().playSound(null, p.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 1.4F, 0.9F);
         }
         if (target.getMobType() == MobType.UNDEAD || (target instanceof Enemy && !(target instanceof Player))) {
            positiveMult = 1.35F;
         }
      }

      target.invulnerableTime = 0;
      float baseDamage = BalanceRules.damage(this.getAttributeValue(Attributes.ATTACK_DAMAGE) * scale * positiveMult, BalanceRules.Category.BOSS_ATTACK);
      String victimKey = MahoragaAdaptStore.keyOfEntity(target);
      String slot = MahoragaAdaptStore.DEALT + victimKey;
      boolean adapted = this.ally() && victimKey != null && this.ownHits.getOrDefault(slot, 0) >= OWN_CLEAR;
      DamageSource mainSource = adapted
         ? new DamageSource(this.damageSources().genericKill().typeHolder(), this, this)
         : this.damageSources().mobAttack(this);
      float finalDamage = adapted ? baseDamage * MahoragaAdaptStore.ADAPTED_DAMAGE : baseDamage;

      boolean accepted;
      try {
         AttackTypes.mark(AttackTypes.TEN_SHADOWS);
         if (!adapted && armorPierceRatio > 0.0F) {
            float normalPart = finalDamage * (1.0F - armorPierceRatio);
            float piercePart = finalDamage * armorPierceRatio;
            boolean ok1 = owner != null ? CombatSafety.hurt(owner, target, mainSource, normalPart) : target.hurt(mainSource, normalPart);
            target.invulnerableTime = 0;
            DamageSource pierceSrc = new DamageSource(this.damageSources().magic().typeHolder(), this, this);
            boolean ok2 = owner != null ? CombatSafety.hurt(owner, target, pierceSrc, piercePart) : target.hurt(pierceSrc, piercePart);
            accepted = ok1 || ok2;
         } else {
            accepted = owner != null ? CombatSafety.hurt(owner, target, mainSource, finalDamage) : target.hurt(mainSource, finalDamage);
         }
      } finally {
         AttackTypes.clear();
      }
      if (!accepted) return;

      if (adapted) {
         this.fx(MahoragaVisuals.FX_TRUE_STRIKE, target.getBoundingBox().getCenter(), Vec3.ZERO, 1.8F, 12, 0L);
      }
      if (this.ally() && victimKey != null) {
         if (adapted) {
            target.getPersistentData().putLong(MahoragaAdaptStore.NO_HEAL_UNTIL, this.level().getGameTime() + MahoragaAdaptStore.ADAPTED_NO_HEAL_TICKS);
            target.getPersistentData().putBoolean("SukunaNoHeal", true);
         } else {
            this.turnOwn(slot);
         }
      }

      Vec3 push = target.position().subtract(this.position()).multiply(1.0D, 0.0D, 1.0D);
      if (push.lengthSqr() > 1.0E-4D) {
         push = push.normalize();
         target.push(push.x * 2.6D * knock, Math.min(1.4D, 0.65D * knock), push.z * 2.6D * knock);
         target.hurtMarked = true;
      }
   }

   public void die(DamageSource source) {
      if (!this.level().isClientSide) {
         this.bar.removeAllPlayers();
         ServerPlayer killer = CombatSettings.caster(source);
         if (this.ally() && this.summonerPlayer() != null) this.shareAdaptation(this.summonerPlayer());
         this.tickRitual();
         int state = this.ritualState();
         if (state == RITUAL_RUNNING) {
            ServerPlayer owner = this.summonerPlayer();
            if (MahoragaRitualRules.reward(state, owner != null && owner.isAlive() && owner.level() == this.level(), killer == owner)) {
               this.succeed(killer);
            } else {
               this.fail("\u5fc5\u987b\u7531\u5b58\u6d3b\u4e14\u5728\u6311\u6218\u8303\u56f4\u5185\u7684\u53ec\u5524\u8005\u51fb\u8d25\u9b54\u865a\u7f57", owner);
            }
            state = this.ritualState();
         }

         this.fxSummoner(MahoragaVisuals.WHEEL_END, MahoragaVisuals.WHEEL_END, this.position(), 0.0F, 0L);
         if (!this.ally() && state != RITUAL_FAILED) {
            ItemStack wheel = ((Item)VoidContent.MAHORAGA_WHEEL.get()).getDefaultInstance();
            wheel.setDamageValue(0);
            this.spawnAtLocation(wheel);
         } else if (killer != null) {
            killer.displayClientMessage(Component.literal("\u8fd9\u53ea\u9b54\u865a\u7f57\u7684\u8c03\u4f0f\u4eea\u5f0f\u5df2\u7ecf\u5931\u8d25\u4e86\uff0c\u5c38\u4f53\u4e0d\u4f1a\u7559\u4e0b\u6cd5\u8f6e").setStyle(Style.EMPTY.withColor(16751194)), false);
         }
      }
      super.die(source);
   }

   public void remove(Entity.RemovalReason reason) {
      if (!this.level().isClientSide && this.ally() && this.summonerPlayer() != null) this.shareAdaptation(this.summonerPlayer());
      if (!this.level().isClientSide && !reason.shouldSave()) {
         this.fxSummoner(MahoragaVisuals.WHEEL_END, MahoragaVisuals.WHEEL_END, this.position(), 0.0F, 0L);
      }
      super.remove(reason);
   }
}
