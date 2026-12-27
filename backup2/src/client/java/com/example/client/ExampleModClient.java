package com.example.client;

import com.example.ExampleMod;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public class ExampleModClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("commandpanel", "main"));
		KeyMapping openKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.commandpanel.open", InputConstants.KEY_J, category));

		// 우클릭: 패널 열기 / J를 누른 채 우클릭: 원래 화면
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!level.isClientSide()
					|| hand != net.minecraft.world.InteractionHand.MAIN_HAND
					|| player.isShiftKeyDown()
					|| openKey.isDown()
					|| !player.canUseGameMasterBlocks()
					|| !(level.getBlockState(hit.getBlockPos()).getBlock()
					instanceof net.minecraft.world.level.block.CommandBlock)) {
				return net.minecraft.world.InteractionResult.PASS;
			}
			ClientPlayNetworking.send(new ExampleMod.Request(hit.getBlockPos()));
			return net.minecraft.world.InteractionResult.FAIL;
		});

		ClientPlayNetworking.registerGlobalReceiver(ExampleMod.Show.TYPE, (payload, context) ->
				context.client().gui.setScreen(new CommandChainScreen(
						payload.positions(), payload.commands(), payload.flags())));
	}
}

// 목록 화면
class CommandChainScreen extends Screen {
	private static final String[] ARROW = {
			"....##....", "...####...", "..######..", ".########.", "##########",
			"...####...", "...####...", "...####...", "...####..."};
	private static final String[] CONDITIONAL_ARROW = {
			"....##....", "...####...", "..######..", ".########.", "##########",
			"##########", "####..####", "###....###", "##......##"};

	private final List<BlockPos> positions;
	private final List<String> originals;
	private final List<Integer> originalFlags;
	private final List<Integer> flags;
	final List<String> commands;
	private final List<int[]> icons = new ArrayList<>(); // {블록 번호, y}
	int selected = 0;
	private int page = 0;
	private int rows = 1;

	CommandChainScreen(List<BlockPos> positions, List<String> commands, List<Integer> flags) {
		super(Component.literal("커맨드 블록 편집"));
		this.positions = new ArrayList<>(positions);
		this.originals = new ArrayList<>(commands);
		this.commands = new ArrayList<>(commands);
		this.originalFlags = new ArrayList<>(flags);
		this.flags = new ArrayList<>(flags);
	}

	void select(int index) {
		selected = index;
		page = index / rows;
	}

	@Override
	protected void init() {
		icons.clear();
		rows = Math.max(1, (this.height - 44) / 23);
		int pages = Math.max(1, (commands.size() + rows - 1) / rows);
		page = Math.min(page, pages - 1);
		int boxWidth = this.width - 138;

		for (int i = page * rows; i < Math.min(commands.size(), (page + 1) * rows); i++) {
			final int index = i;
			int y = 10 + (i - page * rows) * 23;
			icons.add(new int[]{index, y});

			StringWidget number = new StringWidget(4, y + 5, 22, 10, label(index), this.font);
			addRenderableWidget(number);

			addRenderableWidget(Button.builder(Component.empty(), b -> {
						int f = flags.get(index);
						flags.set(index, (f & ~3) | (((f & 3) + 1) % 3));
						b.setTooltip(Tooltip.create(typeName(index)));
						number.setMessage(label(index));
					}).bounds(28, y, 32, 20)
					.tooltip(Tooltip.create(typeName(index))).build());

			addRenderableWidget(Button.builder(Component.empty(), b -> {
						flags.set(index, flags.get(index) ^ 4);
						number.setMessage(label(index));
					}).bounds(62, y, 20, 20)
					.tooltip(Tooltip.create(Component.literal("무조건 / 조건부"))).build());

			addRenderableWidget(Button.builder(Component.empty(), b -> {
						flags.set(index, flags.get(index) ^ 8);
						number.setMessage(label(index));
					}).bounds(84, y, 20, 20)
					.tooltip(Tooltip.create(Component.literal("레드스톤 필요 / 항상 활성"))).build());

			EditBox box = new EditBox(this.font, 106, y, boxWidth, 20,
					Component.literal("명령어 " + (i + 1)));
			box.setMaxLength(32500);
			box.setValue(commands.get(i));
			box.setResponder(text -> {
				commands.set(index, text);
				selected = index;
				number.setMessage(label(index));
			});
			addRenderableWidget(box);

			addRenderableWidget(Button.builder(Component.empty(), b -> {
						selected = index;
						this.minecraft.gui.setScreen(new CommandDetailScreen(this, index));
					}).bounds(this.width - 28, y, 20, 20)
					.tooltip(Tooltip.create(Component.literal("자세히 보기"))).build());

			if (index == selected) setFocused(box);
		}

		int bottom = this.height - 28;
		int center = this.width / 2;

		addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1))
				.bounds(center - 130, bottom, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal("저장"), b -> {
			ClientPlayNetworking.send(new ExampleMod.Save(positions, commands, flags));
			onClose();
		}).bounds(center - 105, bottom, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal("취소"), b -> onClose())
				.bounds(center + 5, bottom, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1))
				.bounds(center + 110, bottom, 20, 20).build());
	}

	// 버튼을 그린 뒤 그 위에 아이콘을 그린다
	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		int v = (int) (System.currentTimeMillis() / 500 % 4) * 16;

		for (int[] icon : icons) {
			int f = flags.get(icon[0]);
			int y = icon[1];
			boolean conditional = (f & 4) != 0;

			// 블록 종류
			String name = "command_block";
			if ((f & 3) == 1) name = "chain_command_block";
			if ((f & 3) == 2) name = "repeating_command_block";
			name += conditional ? "_conditional" : "_front";
			graphics.blit(GuiPipeline.TEXTURED,
					Identifier.fromNamespaceAndPath("minecraft", "textures/block/" + name + ".png"),
					36, y + 2, 0, v, 16, 16, 16, 64);

			// 화살표
			String[] arrow = conditional ? CONDITIONAL_ARROW : ARROW;
			int color = conditional ? 0xFFFFD43B : 0xFFFFFFFF;
			for (int row = 0; row < arrow.length; row++) {
				for (int col = 0; col < arrow[row].length(); col++) {
					if (arrow[row].charAt(col) == '#') {
						graphics.fill(67 + col, y + 5 + row, 68 + col, y + 6 + row, color);
					}
				}
			}

			// 레드스톤
			Item power = (f & 8) != 0 ? Items.REDSTONE_BLOCK : Items.REDSTONE;
			graphics.item(new ItemStack(power), 86, y + 2);

			// 책, 긴 명령어는 노란 점
			graphics.item(new ItemStack(Items.WRITABLE_BOOK), this.width - 26, y + 2);
			if (this.font.width(commands.get(icon[0])) > this.width - 146) {
				graphics.fill(this.width - 13, y + 2, this.width - 10, y + 5, 0xFFFFFF00);
			}
		}
	}

	private void turn(int amount) {
		int pages = Math.max(1, (commands.size() + rows - 1) / rows);
		page = Math.max(0, Math.min(pages - 1, page + amount));
		selected = page * rows;
		rebuildWidgets();
	}

	private Component typeName(int index) {
		int type = flags.get(index) & 3;
		if (type == 1) return Component.literal("연쇄형");
		if (type == 2) return Component.literal("반복형");
		return Component.literal("반응형");
	}

	private Component label(int index) {
		boolean changed = !commands.get(index).equals(originals.get(index))
				|| !flags.get(index).equals(originalFlags.get(index));
		return Component.literal((index + 1) + (changed ? "*" : ""));
	}
}

// 큰 편집 화면
class CommandDetailScreen extends Screen {
	private static final ChatFormatting[] COLORS = {
			ChatFormatting.GREEN, ChatFormatting.LIGHT_PURPLE, ChatFormatting.GOLD,
			ChatFormatting.AQUA, ChatFormatting.YELLOW};

	private final CommandChainScreen parent;
	private final List<StringWidget> preview = new ArrayList<>();
	private int current;
	private int scroll = 0;

	CommandDetailScreen(CommandChainScreen parent, int index) {
		super(Component.literal("자세히 보기"));
		this.parent = parent;
		this.current = index;
	}

	@Override
	protected void init() {
		preview.clear();
		int half = this.width / 2;

		addRenderableWidget(new StringWidget(8, 8, half, 10,
				Component.literal((current + 1) + "번 블록 / 전체 " + parent.commands.size()),
				this.font));

		MultiLineEditBox box = MultiLineEditBox.builder().setX(8).setY(22)
				.build(this.font, half - 12, this.height - 56, Component.literal("명령어"));
		box.setCharacterLimit(100000);
		box.setValue(format(parent.commands.get(current)));
		box.setValueListener(text -> {
			parent.commands.set(current, text.replaceAll("\n *", ""));
			refreshPreview();
		});
		addRenderableWidget(box);
		setFocused(box);
		refreshPreview();

		int bottom = this.height - 28;

		addRenderableWidget(Button.builder(Component.literal("<"), b -> move(-1))
				.bounds(half - 80, bottom, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal("완료"), b -> onClose())
				.bounds(half - 50, bottom, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> move(1))
				.bounds(half + 60, bottom, 20, 20).build());
	}

	@Override
	public void onClose() {
		parent.select(current);
		this.minecraft.gui.setScreen(parent);
	}

	private void move(int amount) {
		current = Math.max(0, Math.min(parent.commands.size() - 1, current + amount));
		scroll = 0;
		rebuildWidgets();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX > this.width / 2.0) {
			scroll = Math.max(0, scroll - (int) Math.signum(scrollY) * 3);
			refreshPreview();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	private void refreshPreview() {
		preview.forEach(this::removeWidget);
		preview.clear();

		String[] lines = format(parent.commands.get(current)).split("\n", -1);
		int visible = Math.max(1, (this.height - 56) / 10);
		scroll = Math.min(scroll, Math.max(0, lines.length - visible));
		int maxWidth = this.width / 2 - 12;
		int depth = 0;

		for (int i = 0; i < Math.min(lines.length, scroll + visible); i++) {
			MutableComponent line = Component.empty();
			int used = 0;
			for (char c : lines[i].toCharArray()) {
				if (c == '}' || c == ']') depth = Math.max(0, depth - 1);
				boolean bracket = c == '{' || c == '[' || c == '}' || c == ']';
				ChatFormatting color = depth == 0 && !bracket
						? ChatFormatting.WHITE : COLORS[depth % COLORS.length];
				if (c == '{' || c == '[') depth++;

				used += this.font.width(String.valueOf(c));
				if (used <= maxWidth) {
					line.append(Component.literal(String.valueOf(c)).withStyle(color));
				}
			}
			if (i >= scroll) {
				StringWidget widget = new StringWidget(this.width / 2 + 4,
						22 + (i - scroll) * 10, maxWidth, 10, line, this.font);
				preview.add(addRenderableWidget(widget));
			}
		}
	}

	private static String format(String command) {
		StringBuilder out = new StringBuilder();
		int depth = 0;
		char quote = 0;
		boolean escaped = false;
		boolean newLine = false;

		for (char c : command.toCharArray()) {
			if (quote != 0) {
				out.append(c);
				if (escaped) escaped = false;
				else if (c == '\\') escaped = true;
				else if (c == quote) quote = 0;
				continue;
			}
			boolean close = c == '}' || c == ']';
			if (close) depth = Math.max(0, depth - 1);

			if ((newLine || close || c == '{' || c == '[') && c != ' ' && out.length() > 0) {
				out.append('\n').append(" ".repeat(depth));
				newLine = false;
			}
			out.append(c);

			if (c == '"' || c == '\'') quote = c;
			if (c == '{' || c == '[') {
				depth++;
				newLine = true;
			}
			if (c == ',') newLine = true;
		}
		return out.toString();
	}
}