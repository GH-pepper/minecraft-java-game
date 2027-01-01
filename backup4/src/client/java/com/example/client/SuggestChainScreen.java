package com.example.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

// 목록 화면 + 게임의 자동완성
class SuggestChainScreen extends CommandChainScreen {
    private final List<EditBox> boxes = new ArrayList<>();
    private final List<CommandSuggestions> helpers = new ArrayList<>();
    private final List<String> lastValues = new ArrayList<>();
    private int active = -1;

    SuggestChainScreen(List<BlockPos> positions, List<String> commands, List<Integer> flags) {
        super(positions, commands, flags);
    }

    @Override
    protected void init() {
        super.init();
        boxes.clear();
        helpers.clear();
        lastValues.clear();
        active = -1;

        for (GuiEventListener child : this.children()) {
            if (child instanceof EditBox box) {
                boxes.add(box);
                helpers.add(new CommandSuggestions(this.minecraft, this, box, this.font,
                        true, true, 0, 5, box.getY() < 140, Integer.MIN_VALUE));
                lastValues.add(null);
            }
        }
    }

    private void sync() {
        int focused = boxes.indexOf(this.getFocused());
        if (focused != active) {
            if (active >= 0) {
                helpers.get(active).setAllowSuggestions(false);
                helpers.get(active).updateCommandInfo();
            }
            active = focused;
            if (active >= 0) {
                helpers.get(active).setAllowSuggestions(true);
                lastValues.set(active, null);
            }
        }
        for (int i = 0; i < boxes.size(); i++) {
            String value = boxes.get(i).getValue();
            if (!value.equals(lastValues.get(i))) {
                lastValues.set(i, value);
                helpers.get(i).updateCommandInfo();
            }
        }
    }

    private void remember() {
        lastValues.set(active, boxes.get(active).getValue());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        sync();
        super.extractRenderState(graphics);
        if (active >= 0) {
            graphics.nextStratum();
            helpers.get(active).extractRenderState(graphics);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (active >= 0 && helpers.get(active).keyPressed(event)) {
            remember();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (active >= 0 && helpers.get(active).mouseClicked(event)) {
            remember();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (active >= 0 && helpers.get(active).mouseScrolled(scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
