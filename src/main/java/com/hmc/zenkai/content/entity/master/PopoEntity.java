package com.hmc.zenkai.content.entity.master;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.master.ShadowWavesService;
import com.hmc.zenkai.feature.master.SimpleMasterService;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.List;

/** Mr. Popo, que cuida la Habitación del Tiempo: oleadas de sombras para entrenar y un plato al día. */
public class PopoEntity extends ZenkaiMasterEntity {

    public PopoEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public String masterId() { return "popo"; }

    @Override
    protected String openKey() { return "dialogue.zenkai.choice.popo"; }

    /** Lo que sobresale de la caja (el turbante). */
    @Override
    public float portraitHeight() { return 2.2f; }

    @Override
    protected List<MasterService> services() {
        return List.of(new ShadowWavesService(null), SimpleMasterService.daily(masterId(), "meal", sp -> null, this::serveMeal));
    }

    @Override
    public MasterService service(String id) {
        MasterService waves = ShadowWavesService.byId(id);
        return waves != null ? waves : super.service(id);
    }

    /** Un plato de su despensa: la misma tabla que rellena sus cofres. */
    private void serveMeal(ServerPlayer sp) {
        var table = sp.server.reloadableRegistries().getLootTable(com.hmc.zenkai.content.blockentity.RefillChestBlockEntity.FOOD);
        var params = new LootParams.Builder(sp.serverLevel()).withParameter(LootContextParams.ORIGIN, position()).create(LootContextParamSets.CHEST);
        ItemStack meal = table.getRandomItems(params).stream().filter(s -> s.has(DataComponents.FOOD)).findFirst()
                .orElseGet(() -> new ItemStack(net.minecraft.world.item.Items.COOKED_BEEF, 4));
        Component name = meal.getHoverName();
        SimpleMasterService.give(sp, meal);
        MasterReply.say(sp, masterId(), Component.translatable("messages.zenkai.popo.meal", name));
    }
}
