package dev.xhyrom.beamline.mixin.compat.sable;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import dev.xhyrom.beamline.block.SmartDisplayLinkBlock;
import dev.xhyrom.beamline.block.entity.SmartDisplayLinkBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(SmartDisplayLinkBlock.class)
public class SmartDisplayLinkBlockSableAssemblyMixin implements BlockSubLevelAssemblyListener {
    @Override
    public void afterMove(ServerLevel originLevel, ServerLevel resultingLevel, BlockState newState, BlockPos oldPos, BlockPos newPos) {
        if (originLevel.getBlockEntity(oldPos) instanceof SmartDisplayLinkBlockEntity origin
                && resultingLevel.getBlockEntity(newPos) instanceof SmartDisplayLinkBlockEntity moved) {
            moved.retargetFromSableAssembly(origin, resultingLevel.dimension().location());
        }
    }
}
