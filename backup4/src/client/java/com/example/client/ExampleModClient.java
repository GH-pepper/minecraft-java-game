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
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
		{
			SuggestChainScreen screen = new SuggestChainScreen(
					payload.positions(), payload.commands(), payload.flags());
			screen.outputs = payload.outputs();
			context.client().gui.setScreen(screen);
		});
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
	final List<Integer> flags;
	final List<String> commands;
	private final List<int[]> icons = new ArrayList<>(); // {블록 번호, y}
	private final List<StringWidget> numbers = new ArrayList<>();
	private Button saveButton;
	boolean saved = false;
	List<Component> outputs = List.of(); // 마지막 실행 결과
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
		numbers.clear();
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
			numbers.add(number);
			if (!output(i).getString().isEmpty()) {
				number.setTooltip(Tooltip.create(output(i)));
			}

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
						this.minecraft.gui.setScreen(new SuggestDetailScreen(this, index));
					}).bounds(this.width - 28, y, 20, 20)
					.tooltip(Tooltip.create(Component.literal("자세히 보기"))).build());

			if (index == selected) setFocused(box);
		}

		int bottom = this.height - 28;
		int center = this.width / 2;

		addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1))
				.bounds(center - 130, bottom, 20, 20).build());
		saveButton = addRenderableWidget(Button.builder(Component.literal("저장"), b -> {
			save();
			this.minecraft.gui.setScreen(null);
		}).bounds(center - 105, bottom, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal("취소"), b -> onClose())
				.bounds(center + 5, bottom, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1))
				.bounds(center + 110, bottom, 20, 20).build());
	}

	// 저장하고 화면은 그대로 둔다
	void save() {
		ClientPlayNetworking.send(new ExampleMod.Save(
				positions, new ArrayList<>(commands), new ArrayList<>(flags)));
		originals.clear();
		originals.addAll(commands);
		originalFlags.clear();
		originalFlags.addAll(flags);
		for (int i = 0; i < numbers.size(); i++) {
			numbers.get(i).setMessage(label(icons.get(i)[0]));
		}
		saved = true;
	}

	boolean hasChanges() {
		return !commands.equals(originals) || !flags.equals(originalFlags);
	}

	// Esc 또는 취소: 저장하지 않은 내용이 있으면 먼저 묻는다
	@Override
	public void onClose() {
		if (!hasChanges()) {
			this.minecraft.gui.setScreen(null);
			return;
		}
		this.minecraft.gui.setScreen(new ConfirmScreen(
				discard -> this.minecraft.gui.setScreen(discard ? null : this),
				Component.literal("저장하지 않고 닫을까요?"),
				Component.literal("수정한 내용이 사라집니다.")));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.hasControlDown() && event.key() == InputConstants.KEY_S) {
			save();
			return true;
		}
		return super.keyPressed(event);
	}

	// 버튼을 그린 뒤 그 위에 아이콘을 그린다
	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		saveButton.setMessage(Component.literal(saved && !hasChanges() ? "저장됨" : "저장"));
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

	Component output(int index) {
		return index < outputs.size() ? outputs.get(index) : Component.empty();
	}

	// 게임은 오류 메시지를 빨간색으로 남긴다
	private boolean failed(int index) {
		return isRed(output(index));
	}

	private static boolean isRed(Component text) {
		var color = text.getStyle().getColor();
		if (color != null && color.getValue() == 0xFF5555) return true;
		for (Component part : text.getSiblings()) {
			if (isRed(part)) return true;
		}
		return false;
	}

	private Component label(int index) {
		boolean changed = !commands.get(index).equals(originals.get(index))
				|| !flags.get(index).equals(originalFlags.get(index));
		if (!changed && failed(index)) {
			return Component.literal((index + 1) + "!").withStyle(ChatFormatting.RED);
		}
		return Component.literal((index + 1) + (changed ? "*" : ""));
	}
}

// 큰 편집 화면
class CommandDetailScreen extends Screen {
	private final CommandChainScreen parent;
	private int current;
	private Button doneButton;

	CommandDetailScreen(CommandChainScreen parent, int index) {
		super(Component.literal("자세히 보기"));
		this.parent = parent;
		this.current = index;
	}

	@Override
	protected void init() {
		int half = this.width / 2;

		addRenderableWidget(new StringWidget(8, 8, half, 10,
				Component.literal((current + 1) + "번 블록 / 전체 " + parent.commands.size()),
				this.font));

		// 위쪽 오른쪽: 종류, 조건부, 레드스톤
		addRenderableWidget(Button.builder(Component.empty(), b -> {
					int f = parent.flags.get(current);
					parent.flags.set(current, (f & ~3) | (((f & 3) + 1) % 3));
				}).bounds(this.width - 68, 1, 20, 20)
				.tooltip(Tooltip.create(Component.literal("반응형 / 연쇄형 / 반복형"))).build());
		addRenderableWidget(Button.builder(Component.empty(),
						b -> parent.flags.set(current, parent.flags.get(current) ^ 4))
				.bounds(this.width - 46, 1, 20, 20)
				.tooltip(Tooltip.create(Component.literal("무조건 / 조건부"))).build());
		addRenderableWidget(Button.builder(Component.empty(),
						b -> parent.flags.set(current, parent.flags.get(current) ^ 8))
				.bounds(this.width - 24, 1, 20, 20)
				.tooltip(Tooltip.create(Component.literal("레드스톤 필요 / 항상 활성"))).build());

		MultiLineEditBox box = MultiLineEditBox.builder().setX(8).setY(22)
				.build(this.font, this.width - 16, this.height - 90, Component.literal("명령어"));
		box.setValue(format(parent.commands.get(current)));
		box.setValueListener(text -> {
			String raw = text.replace("\n", "").replace("\u00a0", "");
			parent.commands.set(current, raw.substring(0, Math.min(raw.length(), 32500)));
		});
		addRenderableWidget(box);
		setFocused(box);

		int bottom = this.height - 28;

		addRenderableWidget(Button.builder(Component.literal("<"), b -> move(-1))
				.bounds(half - 80, bottom, 20, 20).build());
		doneButton = addRenderableWidget(Button.builder(Component.literal("완료"), b -> onClose())
				.bounds(half - 50, bottom, 100, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> move(1))
				.bounds(half + 60, bottom, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal("전체 복사"), b -> {
			this.minecraft.keyboardHandler.setClipboard(parent.commands.get(current));
			b.setMessage(Component.literal("복사됨"));
		}).bounds(8, bottom, 60, 20).build());
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.hasControlDown() && event.key() == InputConstants.KEY_S) {
			parent.save();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		parent.select(current);
		this.minecraft.gui.setScreen(parent);
	}

	private void move(int amount) {
		current = Math.max(0, Math.min(parent.commands.size() - 1, current + amount));
		rebuildWidgets();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		doneButton.setMessage(Component.literal(
				parent.saved && !parent.hasChanges() ? "완료 (저장됨)" : "완료"));
		super.extractRenderState(graphics);
		drawIcons(graphics);
		graphics.nextStratum();
		drawColors(graphics);
		drawOutput(graphics);
	}

	private void drawIcons(GuiGraphicsExtractor graphics) {
		int f = parent.flags.get(current);
		boolean conditional = (f & 4) != 0;

		String name = "command_block";
		if ((f & 3) == 1) name = "chain_command_block";
		if ((f & 3) == 2) name = "repeating_command_block";
		name += conditional ? "_conditional" : "_front";
		int v = (int) (System.currentTimeMillis() / 500 % 4) * 16;
		graphics.blit(GuiPipeline.TEXTURED,
				Identifier.fromNamespaceAndPath("minecraft", "textures/block/" + name + ".png"),
				this.width - 66, 3, 0, v, 16, 16, 16, 64);

		String[] arrow = conditional
				? new String[]{"....##....", "...####...", "..######..", ".########.", "##########",
				"##########", "####..####", "###....###", "##......##"}
				: new String[]{"....##....", "...####...", "..######..", ".########.", "##########",
				"...####...", "...####...", "...####...", "...####..."};
		int color = conditional ? 0xFFFFD43B : 0xFFFFFFFF;
		for (int row = 0; row < arrow.length; row++) {
			for (int col = 0; col < arrow[row].length(); col++) {
				if (arrow[row].charAt(col) == '#') {
					graphics.fill(this.width - 41 + col, 6 + row, this.width - 40 + col, 7 + row, color);
				}
			}
		}

		Item power = (f & 8) != 0 ? Items.REDSTONE_BLOCK : Items.REDSTONE;
		graphics.item(new ItemStack(power), this.width - 22, 3);
	}

	// 입력칸 아래에 마지막 실행 결과를 두 줄까지 보여준다
	private void drawOutput(GuiGraphicsExtractor graphics) {
		Component output = parent.output(current);
		Component text = output.getString().isEmpty()
				? Component.literal("실행 결과 없음").withStyle(ChatFormatting.GRAY)
				: output;
		var lines = this.font.split(text, this.width - 16);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			graphics.text(this.font, lines.get(i), 8, this.height - 52 + i * 10, 0xFFFFFFFF, true);
		}
	}

	// 입력칸의 글자 위에 색 글자를 덧그린다
	private void drawColors(GuiGraphicsExtractor graphics) {
		int[] palette = {0xFF55FF55, 0xFFFF55FF, 0xFFFFAA00, 0xFF55FFFF, 0xFFFFFF55};

		for (var child : this.children()) {
			if (!(child instanceof MultiLineEditBox box)) continue;

			String text = box.getValue();
			int[] colors = new int[text.length()];
			int depth = 0;
			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				if (c == '}' || c == ']') depth = Math.max(0, depth - 1);
				boolean bracket = "{}[]".indexOf(c) >= 0;
				colors[i] = depth == 0 && !bracket ? 0xFFFFFFFF : palette[depth % palette.length];
				if (c == '{' || c == '[') depth++;
			}

			int left = box.getX() + 4;
			int top = box.getY() + 4 - (int) box.scrollAmount();
			int[] row = {0};

			graphics.enableScissor(box.getX() + 1, box.getY() + 1,
					box.getX() + box.getWidth() - 1, box.getY() + box.getHeight() - 1);
			this.font.getSplitter().splitLines(text, box.getWidth() - 8,
					net.minecraft.network.chat.Style.EMPTY, false, (style, start, end) -> {
						int x = left;
						int y = top + row[0]++ * 9;
						for (int i = start; i < end; i++) {
							String ch = String.valueOf(text.charAt(i));
							graphics.text(this.font, ch, x, y, colors[i], true);
							x += this.font.width(ch);
						}
					});
			graphics.disableScissor();
		}
	}

	static String format(String command) {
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
				out.append('\n').append("\u00a0".repeat(depth));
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
