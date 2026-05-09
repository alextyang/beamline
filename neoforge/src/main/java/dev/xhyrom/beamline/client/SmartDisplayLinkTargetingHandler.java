package dev.xhyrom.beamline.client;

import dev.xhyrom.beamline.BeamlineMod;
import dev.xhyrom.beamline.network.SmartDisplayLinkEditPacket;
import dev.xhyrom.beamline.util.BeamlinePositioning;
import dev.xhyrom.beamline.util.BeamlineLang;
import net.createmod.catnip.outliner.Outliner;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = BeamlineMod.ID, value = Dist.CLIENT)
public class SmartDisplayLinkTargetingHandler {
    private static BlockPos activeLinkPos;
    private static ResourceLocation activeDimension;
    private static int activeSlot = -1;

    public static void start(BlockPos linkPos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null)
            return;

        activeLinkPos = linkPos;
        activeDimension = mc.level.dimension().location();
        activeSlot = mc.player.getInventory().selected;
        mc.player.displayClientMessage(BeamlineLang.translateDirect("smart_display_link.add_mode.start"), true);
    }

    public static boolean isActive() {
        return activeLinkPos != null;
    }

    private static void exit(String messageKey) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && messageKey != null)
            mc.player.displayClientMessage(BeamlineLang.translateDirect(messageKey), true);

        activeLinkPos = null;
        activeDimension = null;
        activeSlot = -1;
    }

    @SubscribeEvent
    public static void clientTick(ClientTickEvent.Post event) {
        if (!isActive())
            return;

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            exit(null);
            return;
        }

        if (mc.screen != null || player.getInventory().selected != activeSlot || !level.dimension().location().equals(activeDimension)) {
            exit("smart_display_link.add_mode.cancel");
            return;
        }

        if (!level.isLoaded(activeLinkPos)) {
            exit("smart_display_link.add_mode.cancel");
            return;
        }

        player.displayClientMessage(BeamlineLang.translateDirect("smart_display_link.add_mode.hint"), true);

        BlockPos hovered = hoveredTargetPos();
        if (hovered == null)
            return;

        var resolvedTarget = BeamlinePositioning.resolveDisplayTarget(level, hovered);
        if (resolvedTarget.isEmpty())
            return;

        if (!BeamlinePositioning.isWithinDisplayLinkRange(level, activeLinkPos, hovered))
            return;

        AABB bounds = resolvedTarget.get().target().getMultiblockBounds(level, resolvedTarget.get().pos());
        Outliner.getInstance().showAABB("beamline_add_target", bounds)
                .colored(0x38b764)
                .lineWidth(1 / 16f);
    }

    @SubscribeEvent
    public static void rightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!isActive() || !event.getLevel().isClientSide)
            return;

        Player player = event.getEntity();
        if (player.isShiftKeyDown()) {
            exit("smart_display_link.add_mode.done");
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }

        BlockPos targetPos = event.getPos();
        Level level = event.getLevel();
        var resolvedTarget = BeamlinePositioning.resolveDisplayTarget(level, targetPos);
        if (resolvedTarget.isEmpty()) {
            exit("smart_display_link.add_mode.cancel");
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }

        if (!BeamlinePositioning.isWithinDisplayLinkRange(level, activeLinkPos, targetPos)) {
            player.displayClientMessage(BeamlineLang.translateDirect("smart_display_link.too_far").withStyle(ChatFormatting.RED), true);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }

        CatnipServices.NETWORK.sendToServer(SmartDisplayLinkEditPacket.addTarget(activeLinkPos, resolvedTarget.get().pos(), level.dimension().location()));
        player.displayClientMessage(BeamlineLang.translateDirect("smart_display_link.add_mode.added").withStyle(ChatFormatting.GREEN), true);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void rightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!isActive() || !event.getLevel().isClientSide)
            return;

        exit("smart_display_link.add_mode.cancel");
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    private static BlockPos hoveredTargetPos() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS)
            return null;
        return hit.getBlockPos();
    }
}
