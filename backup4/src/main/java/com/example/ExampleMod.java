package com.example;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

public class ExampleMod implements ModInitializer {
	private static final int MAX_CHAIN = 64;

	// flags: 0~1번 비트 = 종류(0 반응, 1 연쇄, 2 반복), 4 = 조건적, 8 = 항상 활성
	public record Request(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Request> TYPE =
				new Type<>(Identifier.fromNamespaceAndPath("commandpanel", "request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
				StreamCodec.composite(BlockPos.STREAM_CODEC, Request::pos, Request::new);

		@Override
		public Type<Request> type() {
			return TYPE;
		}
	}

	public record Show(List<BlockPos> positions, List<String> commands, List<Integer> flags,
					   List<Component> outputs)
			implements CustomPacketPayload {
		public static final Type<Show> TYPE =
				new Type<>(Identifier.fromNamespaceAndPath("commandpanel", "show"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = StreamCodec.composite(
				BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Show::positions,
				ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Show::commands,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Show::flags,
				ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), Show::outputs,
				Show::new);

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	public record Save(List<BlockPos> positions, List<String> commands, List<Integer> flags)
			implements CustomPacketPayload {
		public static final Type<Save> TYPE =
				new Type<>(Identifier.fromNamespaceAndPath("commandpanel", "save"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.composite(
				BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Save::positions,
				ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Save::commands,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Save::flags,
				Save::new);

		@Override
		public Type<Save> type() {
			return TYPE;
		}
	}

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Save.TYPE, Save.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!player.canUseGameMasterBlocks()) {
				return;
			}
			ServerLevel level = player.level();
			BlockPos pos = payload.pos();
			if (!pos.closerThan(player.blockPosition(), 16)) {
				return;
			}

			// 연쇄 블록을 보고 있으면 맨 앞까지 거슬러 올라간다
			List<BlockPos> visited = new ArrayList<>();
			while (visited.size() < MAX_CHAIN
					&& level.getBlockState(pos).getBlock() == Blocks.CHAIN_COMMAND_BLOCK) {
				visited.add(pos);
				BlockPos previous = null;
				for (Direction side : Direction.values()) {
					BlockPos next = pos.relative(side);
					if (!visited.contains(next)
							&& level.getBlockEntity(next) instanceof CommandBlockEntity
							&& level.getBlockState(next).getValue(CommandBlock.FACING) == side.getOpposite()) {
						previous = next;
						break;
					}
				}
				if (previous == null) {
					break;
				}
				pos = previous;
			}

			List<BlockPos> positions = new ArrayList<>();
			List<String> commands = new ArrayList<>();
			List<Integer> flags = new ArrayList<>();
			List<Component> outputs = new ArrayList<>();

			while (positions.size() < MAX_CHAIN
					&& !positions.contains(pos)
					&& level.getBlockEntity(pos) instanceof CommandBlockEntity block) {
				BlockState state = level.getBlockState(pos);
				positions.add(pos);
				commands.add(block.getCommandBlock().getCommand());
				flags.add(readFlags(state, block));
				outputs.add(block.getCommandBlock().getLastOutput());
				pos = pos.relative(state.getValue(CommandBlock.FACING));
			}

			if (!positions.isEmpty()) {
				ServerPlayNetworking.send(player, new Show(positions, commands, flags, outputs));
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(Save.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!player.canUseGameMasterBlocks()
					|| payload.positions().size() != payload.commands().size()
					|| payload.positions().size() != payload.flags().size()
					|| payload.positions().size() > MAX_CHAIN) {
				return;
			}
			ServerLevel level = player.level();

			for (int i = 0; i < payload.positions().size(); i++) {
				BlockPos pos = payload.positions().get(i);
				if (pos.closerThan(player.blockPosition(), 128)
						&& level.getBlockEntity(pos) instanceof CommandBlockEntity block) {
					apply(level, pos, block, payload.commands().get(i), payload.flags().get(i));
				}
			}
		});
	}

	private static int readFlags(BlockState state, CommandBlockEntity block) {
		int flags = 0;
		if (state.getBlock() == Blocks.CHAIN_COMMAND_BLOCK) flags = 1;
		if (state.getBlock() == Blocks.REPEATING_COMMAND_BLOCK) flags = 2;
		if (state.getValue(CommandBlock.CONDITIONAL)) flags |= 4;
		if (block.isAutomatic()) flags |= 8;
		return flags;
	}

	private static void apply(ServerLevel level, BlockPos pos, CommandBlockEntity block,
							  String command, int flags) {
		BlockState state = level.getBlockState(pos);
		if (command.equals(block.getCommandBlock().getCommand()) && flags == readFlags(state, block)) {
			return;
		}

		Block type = Blocks.COMMAND_BLOCK;
		if ((flags & 3) == 1) type = Blocks.CHAIN_COMMAND_BLOCK;
		if ((flags & 3) == 2) type = Blocks.REPEATING_COMMAND_BLOCK;

		BlockState newState = type.defaultBlockState()
				.setValue(CommandBlock.FACING, state.getValue(CommandBlock.FACING))
				.setValue(CommandBlock.CONDITIONAL, (flags & 4) != 0);
		boolean typeChanged = state.getBlock() != type;

		if (newState != state) {
			level.setBlock(pos, newState, 2);
			block.setBlockState(newState);
			level.getChunkAt(pos).setBlockEntity(block);
		}
		block.getCommandBlock().setCommand(command);
		block.setAutomatic((flags & 8) != 0);
		if (typeChanged) {
			block.onModeSwitch();
		}
		block.setChanged();
		level.sendBlockUpdated(pos, state, newState, 3);
	}
}