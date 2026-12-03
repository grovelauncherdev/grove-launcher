package gg.grove.launcher.crash;

import java.util.List;

public record CrashAnalysis(
        boolean found,
        String title,
        String summary,
        List<String> steps,
        List<String> mods,
        String logPath,
        String excerpt
) {
    public static CrashAnalysis none() {
        return new CrashAnalysis(
                false,
                "Краш-лог не найден",
                "Игра ещё не падала или лог уже очищен.",
                List.of("Запустите игру и попробуйте снова."),
                List.of(),
                null,
                ""
        );
    }
}
