package com.example.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

// summon 명령어의 NBT를 읽기 쉬운 줄로 정리한다
final class NbtSummary {
    private static final String[][] SLOTS = {
            {"head", "머리"}, {"chest", "가슴"}, {"legs", "다리"}, {"feet", "발"},
            {"mainhand", "주 손"}, {"offhand", "보조 손"}};

    // summon 명령어가 아니거나 NBT가 없으면 빈 목록
    static List<Component> lines(String command) {
        List<Component> lines = new ArrayList<>();
        int summon = command.indexOf("summon ");
        if (summon < 0) return lines;
        int start = command.indexOf('{', summon);
        if (start < 0) return lines;

        CompoundTag root;
        try {
            root = TagParser.parseCompoundFully(command.substring(start));
        } catch (CommandSyntaxException e) {
            lines.add(Component.literal("NBT가 아직 완성되지 않았거나 잘못됐습니다."));
            return lines;
        }

        String[] words = command.substring(summon + 7, start).trim().split(" ");
        lines.add(Component.literal("소환: ").append(name("entity", words[0])));

        for (String key : root.keySet()) {
            Tag value = root.get(key);
            if (key.equals("equipment") && value instanceof CompoundTag equipment) {
                for (String[] slot : SLOTS) {
                    if (equipment.get(slot[0]) instanceof CompoundTag item) {
                        lines.add(item(slot[1], item));
                    }
                }
            } else if (key.equals("CustomName")) {
                Tag text = value instanceof CompoundTag compound ? compound.get("text") : value;
                lines.add(Component.literal("이름: " + plain(text == null ? value : text)));
            } else if (key.equals("Tags") && value instanceof ListTag list) {
                List<String> tags = new ArrayList<>();
                for (Tag tag : list) tags.add(plain(tag));
                lines.add(Component.literal("태그: " + String.join(", ", tags)));
            } else {
                String label = switch (key) {
                    case "NoAI" -> "AI 없음";
                    case "Silent" -> "소리 없음";
                    case "Invulnerable" -> "무적";
                    default -> key;
                };
                String shown = plain(value);
                if (shown.equals("1b")) shown = "켜짐";
                if (shown.equals("0b")) shown = "꺼짐";
                lines.add(Component.literal(label + ": " + shown));
            }
        }
        return lines;
    }

    private static Component item(String slot, CompoundTag item) {
        Tag id = item.get("id");
        Tag count = item.get("count");
        var line = Component.literal(slot + ": ").append(name("item", id == null ? "?" : plain(id)));
        if (count != null && !plain(count).equals("1")) line.append(" x" + plain(count));
        return line;
    }

    // 게임에 번역된 이름이 있으면 그것을, 없으면 id를 그대로 쓴다
    private static Component name(String type, String id) {
        String path = id.contains(":") ? id.replace(':', '.') : "minecraft." + id;
        String key = type + "." + path;
        if (Language.getInstance().has(key)) return Component.translatable(key);
        String block = "block." + path;
        if (type.equals("item") && Language.getInstance().has(block)) return Component.translatable(block);
        return Component.literal(id);
    }

    private static String plain(Tag tag) {
        return tag.asString().orElse(tag.toString());
    }
}
