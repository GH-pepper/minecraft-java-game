package com.example.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// summon NBT의 태그 이름 추천 목록
final class TagSuggestions {
    // caret: 입력한 뒤 커서가 갈 위치 (insert 안에서의 글자 수)
    record Tag(String insert, int caret, String description, String only) {
        String name() {
            return insert.substring(0, insert.indexOf(':'));
        }
    }

    // start: 지금 치고 있는 태그 이름이 시작하는 위치
    record Result(int start, List<Tag> tags) {
    }

    private static final List<Tag> ALL = new ArrayList<>();

    private static void add(String insert, String description, String only) {
        // ^ 표시는 커서 위치
        int caret = insert.indexOf('^');
        if (caret < 0) caret = insert.length();
        ALL.add(new Tag(insert.replace("^", ""), caret, description, only));
    }

    static {
        add("NoAI:1b", "AI 끄기", "");
        add("NoGravity:1b", "중력 무시", "");
        add("Invulnerable:1b", "무적", "");
        add("Silent:1b", "소리 없음", "");
        add("PersistenceRequired:1b", "자연 디스폰 방지", "");
        add("Invisible:1b", "투명화", "");
        add("Glowing:1b", "윤곽선 표시", "");
        add("CustomName:{text:\"^\"}", "이름", "");
        add("CustomNameVisible:1b", "이름 항상 표시", "");
        add("Tags:[\"^\"]", "타겟용 태그", "");
        add("Rotation:[^0.0f,0.0f]", "시선 각도 [가로, 세로]", "");
        add("Motion:[^0.0d,0.5d,0.0d]", "움직임 [X, Y, Z]", "");
        add("Passengers:[{id:\"^\"}]", "태울 엔티티", "");
        add("Small:1b", "작은 크기", "armor_stand");
        add("Marker:1b", "히트박스 없음", "armor_stand");
        add("transformation:{^}", "위치, 회전, 크기", "_display");
        add("billboard:\"^center\"", "시점 따라 회전", "_display");
        add("interpolation_duration:^10", "변형 시간(틱)", "_display");
    }

    // before: 커서 앞의 한 줄 명령어. 추천할 것이 없으면 null
    static Result find(String before) {
        int summon = before.indexOf("summon ");
        if (summon < 0) return null;
        int open = before.indexOf('{', summon);
        if (open < 0) return null;

        int depth = 0;
        int keyStart = -1;
        char quote = 0;
        for (int i = open; i < before.length(); i++) {
            char c = before.charAt(i);
            if (quote != 0) {
                if (c == '\\') i++;
                else if (c == quote) quote = 0;
                continue;
            }
            if (c == '"' || c == '\'') quote = c;
            else if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') depth--;
            if (depth == 1 && (c == '{' || c == ',')) keyStart = i + 1;
        }
        if (quote != 0 || depth != 1 || keyStart < 0) return null;
        while (keyStart < before.length() && before.charAt(keyStart) == ' ') keyStart++;

        String typed = before.substring(keyStart);
        if (!typed.matches("[A-Za-z_]*")) return null;

        String entity = before.substring(summon + 7, open).trim().split(" ")[0];
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<Tag> found = new ArrayList<>();
        for (Tag tag : ALL) {
            if (entity.endsWith(tag.only()) && tag.name().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                found.add(tag);
            }
        }
        return found.isEmpty() ? null : new Result(keyStart, found);
    }
}
