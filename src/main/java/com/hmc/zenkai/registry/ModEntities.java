package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.master.KaioEntity;
import com.hmc.zenkai.content.entity.master.KamiEntity;
import com.hmc.zenkai.content.entity.master.KorinEntity;
import com.hmc.zenkai.content.entity.master.ToriBotEntity;
import com.hmc.zenkai.content.entity.master.BillsEntity;
import com.hmc.zenkai.content.entity.master.WhisEntity;
import com.hmc.zenkai.content.entity.misc.IsaacEntity;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.content.entity.misc.ShadowKintounEntity;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity;
import com.hmc.zenkai.content.entity.misc.KintounEntity;
import com.hmc.zenkai.content.entity.otherworld.OgreEntity;
import com.hmc.zenkai.content.entity.otherworld.YemmaEntity;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity;
import com.hmc.zenkai.content.entity.technique.ClashOrbEntity;
import com.hmc.zenkai.content.entity.technique.KiArrowEntity;
import com.hmc.zenkai.content.entity.technique.KiLingeringZoneEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Zenkai.MOD_ID);

    public static final Supplier<EntityType<SpacePodEntity>> SPACE_POD =
            ENTITY_TYPES.register("space_pod",() -> EntityType.Builder.of(SpacePodEntity::new, MobCategory.CREATURE)
                    .sized(2.45f,2.5f).build("space_pod"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.CapsuleShipEntity>> CAPSULE_SHIP =
            ENTITY_TYPES.register("capsule_ship", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.misc.CapsuleShipEntity>of(
                            com.hmc.zenkai.content.entity.misc.CapsuleShipEntity::new, MobCategory.MISC)
                    .sized(7f, 10f).clientTrackingRange(16).updateInterval(1).fireImmune().build("capsule_ship"));

    public static final Supplier<EntityType<KintounEntity>> KINTOUN =
            ENTITY_TYPES.register("kintoun",() -> EntityType.Builder.of(KintounEntity::new, MobCategory.CREATURE)
                    .sized(2.3f,0.8f).build("kintoun"));

    public static final Supplier<EntityType<ShadowKintounEntity>> SHADOW_KINTOUN =
            ENTITY_TYPES.register("kintoun_shadow",() -> EntityType.Builder.of(ShadowKintounEntity::new, MobCategory.CREATURE)
                    .sized(2.3f,0.8f).build("kintoun_shadow"));

    public static final Supplier<EntityType<ShenLongEntity>> SHENLONG =
            ENTITY_TYPES.register("shenlong",() -> EntityType.Builder.of(ShenLongEntity::new, MobCategory.MISC)
                    .sized(5f,15f).build("shenlong"));

    public static final Supplier<EntityType<NamekianWarriorEntity>> NAMEKIAN_WARRIOR =
            ENTITY_TYPES.register("namekian_warrior",() -> EntityType.Builder.of(NamekianWarriorEntity::new, MobCategory.CREATURE)
                    .sized(1,2).build("namekian_warrior"));

    public static final Supplier<EntityType<SaibamanEntity>> SAIBAMAN =
            ENTITY_TYPES.register("saibaman",() -> EntityType.Builder.of(SaibamanEntity::new, MobCategory.MONSTER)
                    .sized(1,2f).build("saibaman"));

    /** Cangrejo de cueva de Namek. No spawnea por el juego: lo saca su nido (feature/nest/NamekNestSystem). */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekNautilusEntity>> NAMEK_NAUTILUS =
            ENTITY_TYPES.register("namek_nautilus", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekNautilusEntity::new, MobCategory.MONSTER)
                    .sized(1.0f, 1.2f).eyeHeight(0.6f).build("namek_nautilus"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekJellyfishEntity>> NAMEK_JELLYFISH =
            ENTITY_TYPES.register("namek_jellyfish", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekJellyfishEntity::new, MobCategory.AMBIENT)
                    .sized(0.6f, 0.9f).eyeHeight(0.6f).build("namek_jellyfish"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekCrabEntity>> NAMEK_CRAB =
            ENTITY_TYPES.register("namek_crab", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekCrabEntity::new, MobCategory.CREATURE)
                    .sized(0.95f, 0.7f).eyeHeight(0.6f).build("namek_crab"));

    /** La madre del nido: la pone y la repone feature/nest/NamekNests. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity>> NAMEK_CRAB_MOTHER =
            ENTITY_TYPES.register("namek_crab_mother", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity::new, MobCategory.CREATURE)
                    .sized(2.8f, 2.1f).eyeHeight(1.6f).clientTrackingRange(10).build("namek_crab_mother"));

    /** Saurópodo de Namek: fauna de superficie, con spawn natural (ModBiomeGen.namek + ModEvents). */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekSauropodEntity>> NAMEK_SAUROPOD =
            ENTITY_TYPES.register("namek_sauropod", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekSauropodEntity::new, MobCategory.CREATURE)
                    .sized(1.7f, 2.6f).eyeHeight(2.4f).clientTrackingRange(10).build("namek_sauropod"));

    /** T-Rex (uno solo; hoy solo en Namek): cazador de llanura y colinas; la caja es el torso, cabeza y cola son partes (ModBiomeGen.namekSpawns + ModEvents). */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.TRexEntity>> TREX =
            ENTITY_TYPES.register("trex", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.TRexEntity::new, MobCategory.CREATURE)
                    .sized(2.8f, 3.4f).eyeHeight(3.2f).clientTrackingRange(10).build("trex"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekFrogEntity>> NAMEK_FROG =
            ENTITY_TYPES.register("namek_frog", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekFrogEntity::new, MobCategory.CREATURE)
                    .sized(0.5f, 0.5f).eyeHeight(0.45f).clientTrackingRange(10).build("namek_frog"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity>> NAMEK_TADPOLE =
            ENTITY_TYPES.register("namek_tadpole", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity::new, MobCategory.CREATURE)
                    .sized(0.4f, 0.3f).eyeHeight(0.195f).build("namek_tadpole"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekFishEntity>> NAMEK_FISH =
            ENTITY_TYPES.register("namek_fish", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekFishEntity::new, MobCategory.WATER_CREATURE)
                    .sized(0.9f, 0.7f).eyeHeight(0.45f).clientTrackingRange(10).build("namek_fish"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NamekMantaEntity>> NAMEK_MANTA =
            ENTITY_TYPES.register("namek_manta", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.NamekMantaEntity::new, MobCategory.CREATURE)
                    .sized(2.2f, 0.75f).eyeHeight(0.45f).clientTrackingRange(10).updateInterval(1).build("namek_manta"));

    public static final Supplier<EntityType<NamekianEntity>> NAMEKIAN =
            ENTITY_TYPES.register("namekian",() -> EntityType.Builder.of(NamekianEntity::new, MobCategory.CREATURE)
                    .sized(1,2).build("namekian"));

    public static final Supplier<EntityType<IsaacEntity>> ISAAC =
            ENTITY_TYPES.register("isaac", () -> EntityType.Builder.of(IsaacEntity::new, MobCategory.CREATURE).sized(0.6f, 1.8f).build("isaac"));

    public static final Supplier<EntityType<KiProjectileEntity>> KI_PROJECTILE =
            ENTITY_TYPES.register("ki_projectile", () -> EntityType.Builder
                    .of(KiProjectileEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("ki_projectile"));

    /** LINGERING (TechniqueEffect): zona de daño periódico, nace donde impacta la técnica.
     *  clientTrackingRange(0): nunca se manda al cliente, así que no hace falta renderer — ver
     *  el javadoc de KiLingeringZoneEntity. */
    public static final Supplier<EntityType<KiLingeringZoneEntity>> KI_LINGERING_ZONE =
            ENTITY_TYPES.register("ki_lingering_zone", () -> EntityType.Builder
                    .of(KiLingeringZoneEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(0)
                    .build("ki_lingering_zone"));

    /** Esfera del choque de haces (ClashManager). Visible a cualquiera que la siga: SÍ va al
     *  cliente, a diferencia de KI_LINGERING_ZONE. updateInterval alto porque no se mueve. */
    public static final Supplier<EntityType<ClashOrbEntity>> CLASH_ORB =
            ENTITY_TYPES.register("clash_orb", () -> EntityType.Builder
                    .<ClashOrbEntity>of(ClashOrbEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(8)
                    .updateInterval(1)   // se desliza con cada empujón
                    .noSave()
                    .build("clash_orb"));

    public static final Supplier<EntityType<KiArrowEntity>> KI_ARROW =
            ENTITY_TYPES.register("ki_arrow", () -> EntityType.Builder
                    .of(KiArrowEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(4)
                    .updateInterval(20)
                    .build("ki_arrow"));

    /** Hoja de luz de la técnica LIGHT_BLADE. updateInterval alto: el cliente la mueve por su cuenta
     *  (ver SwordWaveEntity), el servidor solo la corrige de vez en cuando. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.technique.SwordWaveEntity>> SWORD_WAVE =
            ENTITY_TYPES.register("sword_wave", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.technique.SwordWaveEntity>of(
                            com.hmc.zenkai.content.entity.technique.SwordWaveEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .noSave()
                    .build("sword_wave"));

    /** Esfera de la Luna Falsa (ver FalseMoonEntity): flota ~1 min y hace de luna llena para el Oozaru. Se sigue a larga distancia. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.technique.FalseMoonEntity>> FALSE_MOON =
            ENTITY_TYPES.register("false_moon", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.technique.FalseMoonEntity>of(
                            com.hmc.zenkai.content.entity.technique.FalseMoonEntity::new, MobCategory.MISC)
                    .sized(2.0f, 2.0f)
                    .clientTrackingRange(16)
                    .updateInterval(10)
                    .noSave()
                    .build("false_moon"));

    /** Dibujo del Rayo de caramelo (ver CandyBeamEntity): vive unas décimas. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.technique.CandyBeamEntity>> CANDY_BEAM =
            ENTITY_TYPES.register("candy_beam", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.technique.CandyBeamEntity>of(
                            com.hmc.zenkai.content.entity.technique.CandyBeamEntity::new, MobCategory.MISC)
                    .sized(0.2f, 0.2f)
                    .clientTrackingRange(6)
                    .noSave()
                    .build("candy_beam"));

    /** Masa de la técnica ABSORB del Majin (ver AbsorbMassEntity): como la hoja de luz, la mueve el cliente por su cuenta. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.technique.AbsorbMassEntity>> ABSORB_MASS =
            ENTITY_TYPES.register("absorb_mass", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.technique.AbsorbMassEntity>of(
                            com.hmc.zenkai.content.entity.technique.AbsorbMassEntity::new, MobCategory.MISC)
                    .sized(1.2f, 1.0f)
                    .clientTrackingRange(8)
                    .updateInterval(1)   // capullo y regreso: manda el servidor
                    .noSave()
                    .build("absorb_mass"));

    /** Dron de entrenamiento de la cámara de gravedad (Fase 4): lo genera la consola en cada ronda; nunca se guarda. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.TrainingDroneEntity>> TRAINING_DRONE =
            ENTITY_TYPES.register("training_drone", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.misc.TrainingDroneEntity>of(
                            com.hmc.zenkai.content.entity.misc.TrainingDroneEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f)
                    .clientTrackingRange(8)
                    .noSave()
                    .build("training_drone"));

    /** Diana del Tiro al blanco (feature/training/TargetPractice): nunca se guarda. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.PracticeTargetEntity>> PRACTICE_TARGET =
            ENTITY_TYPES.register("practice_target", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.misc.PracticeTargetEntity>of(
                            com.hmc.zenkai.content.entity.misc.PracticeTargetEntity::new, MobCategory.MISC)
                    .sized(1.1f, 1.0f)
                    .clientTrackingRange(6)
                    .updateInterval(1)
                    .noSave()
                    .noSummon()
                    .build("practice_target"));

    /** Muñeco de entrenamiento colocable: herramienta para probar el daño. Se guarda con el mundo. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.TrainingDummyEntity>> TRAINING_DUMMY =
            ENTITY_TYPES.register("training_dummy", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.misc.TrainingDummyEntity>of(
                            com.hmc.zenkai.content.entity.misc.TrainingDummyEntity::new, MobCategory.MISC)
                    .sized(0.7f, 1.95f)
                    .clientTrackingRange(10)
                    .build("training_dummy"));

    public static final Supplier<EntityType<YemmaEntity>> YEMMA =
            ENTITY_TYPES.register("yemma", () -> EntityType.Builder.of(YemmaEntity::new, MobCategory.MISC)
                    .sized(4, 10.0f).build("yemma"));

    /** Gurú sentado en su trono (tools/gen_guru.py, ampliado GuruEntity.MODEL_SCALE): la caja cubre el trono, no la tarima. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.GuruEntity>> GURU =
            ENTITY_TYPES.register("guru", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.namek.GuruEntity::new, MobCategory.MISC)
                    .sized(3.8f, 4.8f).eyeHeight(4.1f).build("guru"));

    /** Uranai Baba: visita a la Tierra de los muertos (muerte permanente). Alto hasta la punta del sombrero (tools/gen_uranai_baba.py). */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.otherworld.UranaiBabaEntity>> URANAI_BABA =
            ENTITY_TYPES.register("uranai_baba", () -> EntityType.Builder
                    .of(com.hmc.zenkai.content.entity.otherworld.UranaiBabaEntity::new, MobCategory.MISC)
                    .sized(0.8f, 2.0f).build("uranai_baba"));

    public static final Supplier<EntityType<KamiEntity>> KAMI =
            ENTITY_TYPES.register("kami", () -> EntityType.Builder.of(KamiEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.9f).build("kami"));

    public static final Supplier<EntityType<KaioEntity>> KAIO =
            ENTITY_TYPES.register("kaio", () -> EntityType.Builder.of(KaioEntity::new, MobCategory.MISC)
                    .sized(0.8f, 1.4f).build("kaio"));

    public static final Supplier<EntityType<KorinEntity>> KORIN =
            ENTITY_TYPES.register("korin", () -> EntityType.Builder.of(KorinEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.2f).build("korin"));

    public static final Supplier<EntityType<ToriBotEntity>> TORIBOT =
            ENTITY_TYPES.register("toribot", () -> EntityType.Builder.of(ToriBotEntity::new, MobCategory.MISC)
                    // Alto hasta la gorra con la flotación del idle (tools/gen_toribot.py); el halo queda fuera.
                    .sized(0.8f, 2.1f).build("toribot"));

    public static final Supplier<EntityType<BillsEntity>> BILLS =
            ENTITY_TYPES.register("bills", () -> EntityType.Builder.of(BillsEntity::new, MobCategory.MISC)
                    // Las orejas sobresalen de la caja a propósito.
                    .sized(0.6f, 2.0f).build("bills"));

    public static final Supplier<EntityType<WhisEntity>> WHIS =
            ENTITY_TYPES.register("whis", () -> EntityType.Builder.of(WhisEntity::new, MobCategory.MISC)
                    .sized(0.7f, 2.2f).build("whis"));

    // Maestros sencillos (tools/gen_maestros.py). No aparecen solos: solo desde un marcador de NPC en una estructura o con huevo.
    /** Mr. Popo (tools/gen_popo.py): cuida la Habitación del Tiempo; da servicios y enseña lo básico. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.PopoEntity>> POPO =
            ENTITY_TYPES.register("popo", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.PopoEntity::new, MobCategory.MISC)
                    .sized(0.8f, 2.0f).build("popo"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.RoshiEntity>> ROSHI =
            ENTITY_TYPES.register("roshi", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.RoshiEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.6f).build("roshi"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.GokuEntity>> GOKU =
            ENTITY_TYPES.register("goku", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.GokuEntity::new, MobCategory.MISC)
                    .sized(0.6f, 2.0f).build("goku"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.VegetaEntity>> VEGETA =
            ENTITY_TYPES.register("vegeta", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.VegetaEntity::new, MobCategory.MISC)
                    .sized(0.6f, 2.0f).build("vegeta"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.FreezerEntity>> FREEZER =
            ENTITY_TYPES.register("freezer", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.FreezerEntity::new, MobCategory.MISC)
                    .sized(0.6f, 2.0f).build("freezer"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.CellEntity>> CELL =
            ENTITY_TYPES.register("cell", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.CellEntity::new, MobCategory.MISC)
                    .sized(0.6f, 2.0f).build("cell"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.BabidiEntity>> BABIDI =
            ENTITY_TYPES.register("babidi", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.BabidiEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.5f).build("babidi"));

    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.master.PiccoloEntity>> PICCOLO =
            ENTITY_TYPES.register("piccolo", () -> EntityType.Builder.of(com.hmc.zenkai.content.entity.master.PiccoloEntity::new, MobCategory.MISC)
                    .sized(0.6f, 2.0f).build("piccolo"));

    /** "Train with your shadow" (ShadowTrainingManager): MISC = nunca spawnea sola de forma
     *  natural, solo la coloca el manager al empezar una sesión — mismo criterio que
     *  Kami/Kaio/Korin/Yemma (NPCs colocados a mano, no mobs de bioma). */
    /** Bills y Whis en guardia: solo existen durante un sparring y no se guardan (feature/training/MasterSparring). */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.SparringMasterEntity>> BILLS_SPARRING =
            ENTITY_TYPES.register("bills_sparring", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.misc.SparringMasterEntity>of(
                    com.hmc.zenkai.content.entity.misc.SparringMasterEntity::new, MobCategory.MISC).sized(0.6f, 2.0f).noSummon().build("bills_sparring"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.SparringMasterEntity>> WHIS_SPARRING =
            ENTITY_TYPES.register("whis_sparring", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.misc.SparringMasterEntity>of(
                    com.hmc.zenkai.content.entity.misc.SparringMasterEntity::new, MobCategory.MISC).sized(0.7f, 2.2f).noSummon().build("whis_sparring"));

    public static final Supplier<EntityType<ShadowCloneEntity>> SHADOW_CLONE =
            ENTITY_TYPES.register("shadow_clone", () -> EntityType.Builder.of(ShadowCloneEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f).build("shadow_clone"));

    /** Ogros del HFIL (propuesta I): misma clase, dos texturas (Goz rojo y Mez azul).
     *  AMBIENT (decisión del usuario, 2026-11-15; antes CREATURE y luego MONSTER). La categoría solo decide
     *  CÓMO los spawnea el servidor, no la IA: CREATURE solo los generaba con el chunk y no los reponía
     *  (el HFIL explorado quedaba vacío); MONSTER los repone cada tick, pero en dificultad pacífica el
     *  servidor apaga el spawn de TODA la categoría (probado: no salían). AMBIENT se intenta cada tick, se
     *  repone y NO se apaga en pacífico (es la de los murciélagos). Cupo ~15 alrededor del jugador, por eso
     *  los grupos de ModBiomeGen.hfilBuild son de 2 a 4. Los AMBIENT también se borran al alejarse el
     *  jugador, y se reponen. Tamaño de jugador: el atributo SCALE (1.2) los agranda. */
    public static final Supplier<EntityType<OgreEntity>> RED_OGRE =
            ENTITY_TYPES.register("red_ogre", () -> EntityType.Builder.of(OgreEntity::new, MobCategory.AMBIENT)
                    .sized(0.6f, 1.8f).build("red_ogre"));

    public static final Supplier<EntityType<OgreEntity>> BLUE_OGRE =
            ENTITY_TYPES.register("blue_ogre", () -> EntityType.Builder.of(OgreEntity::new, MobCategory.AMBIENT)
                    .sized(0.6f, 1.8f).build("blue_ogre"));

    /** Ángeles del capullo de Freezer: tamaño de jugador en el tipo, el atributo SCALE (0.45) los
     *  deja del tamaño de un Vex. No aparecen solos: los pone la estructura frieza_cocoon. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.otherworld.AngelEntity>> ANGEL =
            ENTITY_TYPES.register("angel", () -> EntityType.Builder.of(
                            com.hmc.zenkai.content.entity.otherworld.AngelEntity::new, MobCategory.CREATURE)
                    .sized(0.6f, 1.8f).build("angel"));

    /** Cuerpo de un jugador muerto (inventario + rage forms). Tumbado: caja ancha y baja. Se guarda con el
     *  chunk (lleva los objetos) y se sigue a poca distancia: es un objeto del mundo, no un combatiente. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.PlayerBodyEntity>> PLAYER_BODY =
            ENTITY_TYPES.register("player_body", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.misc.PlayerBodyEntity>of(
                            com.hmc.zenkai.content.entity.misc.PlayerBodyEntity::new, MobCategory.MISC)
                    .sized(1.0f, 0.4f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("player_body"));

    /** Cápsula Hoi-Poi llena lanzada (Fase 6): suelta lo guardado donde cae. */
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.misc.ThrownCapsuleEntity>> THROWN_CAPSULE =
            ENTITY_TYPES.register("thrown_capsule", () -> EntityType.Builder
                    .<com.hmc.zenkai.content.entity.misc.ThrownCapsuleEntity>of(
                            com.hmc.zenkai.content.entity.misc.ThrownCapsuleEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build("thrown_capsule"));

    // Fuerzas de Freezer y Nail (2026-12-23). Solo con huevo o /summon: no aparecen por el juego.
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.ZarbonEntity>> ZARBON =
            ENTITY_TYPES.register("zarbon", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.ZarbonEntity>of(
                            com.hmc.zenkai.content.entity.namek.ZarbonEntity::new, MobCategory.MONSTER)
                    .sized(0.75f, 2.0f).build("zarbon"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>> DODORIA =
            ENTITY_TYPES.register("dodoria", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaForceEntity(type, level, 0x48A8C4, 0.3f), MobCategory.MONSTER)
                    .sized(0.9f, 1.95f).build("dodoria"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>> CUI =
            ENTITY_TYPES.register("cui", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaForceEntity(type, level, 0x3FAF4A, 0.6f), MobCategory.MONSTER)
                    .sized(0.75f, 2.2f).build("cui"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity>> FRIEZA_SOLDIER =
            ENTITY_TYPES.register("frieza_soldier", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity(type, level, com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity.SOLDIER_SKINS, 1f, 1.0f), MobCategory.MONSTER)
                    .sized(0.85f, 2.2f).build("frieza_soldier"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity>> FRIEZA_SCOUT =
            ENTITY_TYPES.register("frieza_scout", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity(type, level, com.hmc.zenkai.content.entity.namek.FriezaSoldierEntity.SCOUT_SKINS, 0.5f, 0.8f), MobCategory.MONSTER)
                    .sized(0.7f, 2.0f).build("frieza_scout"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.GuldoEntity>> GULDO =
            ENTITY_TYPES.register("guldo", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.GuldoEntity>of(
                            com.hmc.zenkai.content.entity.namek.GuldoEntity::new, MobCategory.MONSTER)
                    .sized(0.9f, 1.95f).build("guldo"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>> RECOOME =
            ENTITY_TYPES.register("recoome", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaForceEntity(type, level, 0x2E9E80, 0.5f), MobCategory.MONSTER)
                    .sized(0.75f, 2.0f).build("recoome"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>> BURTER =
            ENTITY_TYPES.register("burter", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaForceEntity(type, level, 0x2E9E80, -0.4f), MobCategory.MONSTER)
                    .sized(0.75f, 2.0f).build("burter"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>> JEICE =
            ENTITY_TYPES.register("jeice", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.FriezaForceEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.FriezaForceEntity(type, level, 0x2E9E80, 0f), MobCategory.MONSTER)
                    .sized(0.75f, 2.0f).build("jeice"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.GinyuEntity>> GINYU =
            ENTITY_TYPES.register("ginyu", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.GinyuEntity>of(
                            (type, level) -> new com.hmc.zenkai.content.entity.namek.GinyuEntity(type, level, 0x2E9E80, 0f), MobCategory.MONSTER)
                    .sized(0.75f, 2.0f).build("ginyu"));
    public static final Supplier<EntityType<com.hmc.zenkai.content.entity.namek.NailEntity>> NAIL =
            ENTITY_TYPES.register("nail", () -> EntityType.Builder.<com.hmc.zenkai.content.entity.namek.NailEntity>of(com.hmc.zenkai.content.entity.namek.NailEntity::new, MobCategory.CREATURE)
                    .sized(0.75f, 2.0f).build("nail"));

    public static void register(IEventBus eventBus) {
        ENTITY_TYPES.register(eventBus);
    }
}