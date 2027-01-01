package com.example.client;

import com.example.client.mixin.MultiLineEditBoxAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

// 큰 편집 화면 + 게임의 자동완성
// 화면에 보이지 않는 한 줄 입력칸(mirror)에 내용을 복사해 두고, 게임 자동완성을 거기에 붙인다
class SuggestDetailScreen extends CommandDetailScreen {
    private MultiLineEditBox box;
    private MultilineTextField field;
    private EditBox mirror;
    private CommandSuggestions helper;
    private String lastValue;
    private int lastCursor;
    private static boolean showSummary = true;
    private String summaryOf;
    private List<Component> summary = List.of();
    private TagSuggestions.Result tags;
    private String tagsFor;
    private String dismissed;
    private int chosen;

    SuggestDetailScreen(CommandChainScreen parent, int index) {
        super(parent, index);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.literal("요약"), b -> showSummary = !showSummary)
                .bounds(this.width - 116, 1, 44, 20).build());
        box = null;
        helper = null;
        lastValue = null;
        tags = null;
        tagsFor = null;

        for (GuiEventListener child : this.children()) {
            if (child instanceof MultiLineEditBox found) box = found;
        }
        if (box == null) return;

        field = ((MultiLineEditBoxAccessor) box).commandpanel$getTextField();
        mirror = new EditBox(this.font, box.getX() + 4, box.getY(), box.getWidth() - 8, 20,
                Component.literal("명령어"));
        mirror.setMaxLength(32500);
        helper = new CommandSuggestions(this.minecraft, this, mirror, this.font,
                true, true, 0, 5, false, Integer.MIN_VALUE);
        helper.setAllowSuggestions(true);
    }

    // 입력하는 즉시 줄 나눔과 들여쓰기를 다시 맞춘다
    private void reformat() {
        String text = box.getValue();
        String formatted = format(strip(text));
        if (formatted.equals(text)) return;

        int cursor = strip(text.substring(0, field.cursor())).length();
        double scroll = box.scrollAmount();
        box.setValue(formatted);
        box.setScrollAmount(scroll);
        field.seekCursor(Whence.ABSOLUTE, position(formatted, cursor));
    }

    // 큰 입력칸의 내용과 커서 위치를 mirror에 옮긴다
    private void sync() {
        if (helper == null) return;
        reformat();
        String text = box.getValue();
        String value = strip(text);
        int cursor = Math.min(value.length(), strip(text.substring(0, field.cursor())).length());
        if (value.equals(lastValue) && cursor == lastCursor) return;

        mirror.setValue(value);
        mirror.setCursorPosition(cursor);
        mirror.setHighlightPos(cursor);
        lastValue = mirror.getValue();
        lastCursor = cursor;
        helper.updateCommandInfo();
    }

    // 자동완성으로 바뀐 내용을 큰 입력칸에 되돌려 놓는다
    private void writeBack() {
        String value = mirror.getValue();
        if (value.equals(lastValue)) return;

        int cursor = mirror.getCursorPosition();
        lastValue = value;
        lastCursor = cursor;

        String formatted = format(value);
        box.setValue(formatted);
        field.seekCursor(Whence.ABSOLUTE, position(formatted, cursor));
    }

    private static String strip(String text) {
        return text.replace("\n", "").replace("\u00a0", "");
    }

    // 한 줄에서의 위치를 줄 바꿈이 들어간 글에서의 위치로 바꾼다
    private static int position(String formatted, int target) {
        int i = 0;
        int count = 0;
        while (i < formatted.length() && count < target) {
            if (formatted.charAt(i) == '\n') {
                i++;
                while (i < formatted.length() && formatted.charAt(i) == '\u00a0') i++;
                continue;
            }
            i++;
            count++;
        }
        return i;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        sync();
        updateTags();
        super.extractRenderState(graphics);
        if (box != null) {
            String count = strip(box.getValue()).length() + "/32500";
            graphics.text(this.font, count, this.width - 8 - this.font.width(count), this.height - 22,
                    0xFFAAAAAA, true);
        }
        if (box != null && showSummary) drawSummary(graphics);
        // 태그 목록이 뜬 동안에는 게임의 [<nbt>] 안내를 숨긴다
        if (tags != null) {
            drawTags(graphics);
        } else if (helper != null) {
            graphics.nextStratum();
            helper.extractRenderState(graphics);
        }
    }

    // 입력칸 오른쪽에 NBT 요약 창을 그린다
    private void drawSummary(GuiGraphicsExtractor graphics) {
        String command = strip(box.getValue());
        if (!command.equals(summaryOf)) {
            summaryOf = command;
            summary = NbtSummary.lines(command);
        }
        if (summary.isEmpty()) return;

        int width = Math.min(160, box.getWidth() / 2);
        List<FormattedCharSequence> rows = new ArrayList<>();
        for (Component line : summary) rows.addAll(this.font.split(line, width - 8));

        int count = Math.min(rows.size(), (box.getHeight() - 12) / 10);
        int left = box.getX() + box.getWidth() - width - 8;
        int top = box.getY() + 3;

        graphics.nextStratum();
        graphics.fill(left, top, left + width, top + count * 10 + 6, 0xF0202020);
        for (int i = 0; i < count; i++) {
            graphics.text(this.font, rows.get(i), left + 4, top + 4 + i * 10, 0xFFFFFFFF, true);
        }
    }

    private void updateTags() {
        if (box == null || this.getFocused() != box || field.hasSelection()) {
            tags = null;
            tagsFor = null;
            return;
        }
        String before = strip(box.getValue().substring(0, field.cursor()));
        if (before.equals(tagsFor)) return;
        tagsFor = before;
        chosen = 0;
        tags = before.equals(dismissed) ? null : TagSuggestions.find(before);
    }

    private int tagRows() {
        return Math.max(1, Math.min(tags.tags().size(), Math.min(8, (box.getHeight() - 8) / 10)));
    }

    private int firstTagRow() {
        return Math.max(0, Math.min(chosen - tagRows() + 1, tags.tags().size() - tagRows()));
    }

    private int tagTop() {
        return box.getY() + box.getHeight() - tagRows() * 10 - 6;
    }

    private int tagWidth() {
        return Math.min(280, box.getWidth() - 12);
    }

    // 입력칸 왼쪽 아래에 태그 목록을 그린다
    private void drawTags(GuiGraphicsExtractor graphics) {
        int left = box.getX() + 4;
        int top = tagTop();
        graphics.nextStratum();
        graphics.fill(left, top, left + tagWidth(), top + tagRows() * 10 + 4, 0xF0202020);
        for (int i = 0; i < tagRows(); i++) {
            int index = firstTagRow() + i;
            TagSuggestions.Tag tag = tags.tags().get(index);
            var line = this.font.split(Component.literal(tag.name() + "  - " + tag.description()), tagWidth() - 8);
            graphics.text(this.font, line.get(0), left + 4, top + 3 + i * 10,
                    index == chosen ? 0xFFFFFF00 : 0xFFAAAAAA, true);
        }
    }

    private void moveChosen(int amount) {
        chosen = Math.floorMod(chosen + amount, tags.tags().size());
    }

    // 고른 태그를 치던 글자 대신 넣는다
    private void accept() {
        TagSuggestions.Tag tag = tags.tags().get(chosen);
        String value = strip(box.getValue());
        String changed = value.substring(0, tags.start()) + tag.insert() + value.substring(tagsFor.length());
        if (changed.length() > 32500) return;

        int cursor = tags.start() + tag.caret();
        String formatted = format(changed);
        box.setValue(formatted);
        field.seekCursor(Whence.ABSOLUTE, position(formatted, cursor));
        dismissed = strip(formatted.substring(0, field.cursor()));
        tags = null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        sync();
        updateTags();
        if (tags != null) {
            int key = event.key();
            if (key == InputConstants.KEY_UP) {
                moveChosen(-1);
                return true;
            }
            if (key == InputConstants.KEY_DOWN) {
                moveChosen(1);
                return true;
            }
            if (key == InputConstants.KEY_TAB) {
                accept();
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                dismissed = tagsFor;
                tags = null;
                return true;
            }
        } else if (helper != null && helper.keyPressed(event)) {
            writeBack();
            return true;
        }
        skipIndent(event.key());
        return super.keyPressed(event);
    }

    // 들여쓰기 옆에서 지우면 들여쓰기를 건너뛰고 실제 글자를 지운다
    private void skipIndent(int key) {
        if (box == null || this.getFocused() != box || field.hasSelection()) return;
        String text = box.getValue();
        int cursor = field.cursor();

        if (key == InputConstants.KEY_BACKSPACE) {
            int i = cursor;
            while (i > 0 && text.charAt(i - 1) == '\u00a0') i--;
            if (i > 0 && text.charAt(i - 1) == '\n') field.seekCursor(Whence.ABSOLUTE, i - 1);
        } else if (key == InputConstants.KEY_DELETE) {
            int i = skipForward(text, cursor);
            if (i != cursor) field.seekCursor(Whence.ABSOLUTE, i);
        }
    }

    private static int skipForward(String text, int i) {
        while (i < text.length() && (text.charAt(i) == '\n' || text.charAt(i) == '\u00a0')) i++;
        return i;
    }

    // { [ " 를 치면 닫는 기호도 넣고, 이미 있는 닫는 기호는 건너뛴다
    @Override
    public boolean charTyped(CharacterEvent event) {
        if (box == null || this.getFocused() != box || field.hasSelection()) {
            return super.charTyped(event);
        }
        String typed = event.codepointAsString();
        String text = box.getValue();
        int next = skipForward(text, field.cursor());
        char after = next < text.length() ? text.charAt(next) : 0;

        if ((typed.equals("}") || typed.equals("]") || typed.equals("\"")) && after == typed.charAt(0)) {
            field.seekCursor(Whence.ABSOLUTE, next + 1);
            return true;
        }

        boolean quoted = inQuote(strip(text.substring(0, field.cursor())));
        boolean handled = super.charTyped(event);
        String closer = typed.equals("{") ? "}" : typed.equals("[") ? "]" : typed.equals("\"") ? "\"" : null;
        if (handled && closer != null && !quoted && (after == 0 || " ,}]".indexOf(after) >= 0)) {
            field.insertText(closer);
            field.seekCursor(Whence.RELATIVE, -1);
        }
        return handled;
    }

    private static boolean inQuote(String text) {
        char quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote == 0) {
                if (c == '"' || c == '\'') quote = c;
            } else if (c == '\\') {
                i++;
            } else if (c == quote) {
                quote = 0;
            }
        }
        return quote != 0;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (tags != null) {
            int left = box.getX() + 4;
            int row = (int) Math.floor((event.y() - tagTop() - 3) / 10);
            if (event.x() >= left && event.x() < left + tagWidth() && row >= 0 && row < tagRows()) {
                chosen = firstTagRow() + row;
                accept();
                return true;
            }
        } else if (helper != null && helper.mouseClicked(event)) {
            writeBack();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tags != null && scrollY != 0) {
            moveChosen(scrollY > 0 ? -1 : 1);
            return true;
        }
        if (helper != null && helper.mouseScrolled(scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
