package tw.liuouo.examreview;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class ExamReviewMod implements ModInitializer {
    private static final Gson GSON = new Gson();
    private static final Random RANDOM = new Random();
    private static final Map<UUID, ExamSession> SESSIONS = new HashMap<>();
    private static final List<Question> QUESTIONS = loadQuestions();

    private static List<String> CURRENT_PLAYLIST_SONGS = null;
    private static int CURRENT_PLAYLIST_INDEX = -1;
    private static volatile boolean IS_PLAYING_PLAYLIST = false;

    @Override
    public void onInitialize() {
        ModConfig.load();
        PlaylistConfig.load();
        MusicPlayerService.init();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("exam")
                    .executes(context -> startExam(context.getSource())));

            dispatcher.register(Commands.literal("answer")
                    .then(Commands.argument("answer", StringArgumentType.greedyString())
                            .executes(context -> answerQuestion(
                                    context.getSource(),
                                    StringArgumentType.getString(context, "answer")
                            ))));
            dispatcher.register(Commands.literal("weather_search")
                    .then(Commands.argument("city", StringArgumentType.string())
                            .executes(context -> queryWeather(
                                    context.getSource(),
                                    StringArgumentType.getString(context, "city")
                            ))));
            dispatcher.register(Commands.literal("playmusic")
                    .then(Commands.literal("list")
                            .executes(context -> listMusic(context.getSource())))
                    .then(Commands.literal("stop")
                            .executes(context -> stopMusic(context.getSource())))
                    .then(Commands.literal("volume")
                            .then(Commands.argument("level", FloatArgumentType.floatArg(-40.0f, 6.0f))
                                    .executes(context -> changeVolume(
                                            context.getSource(),
                                            FloatArgumentType.getFloat(context, "level")
                                    ))))
                    .then(Commands.literal("play")
                            .then(Commands.argument("filename", StringArgumentType.greedyString())
                                    .executes(context -> playMusic(
                                            context.getSource(),
                                            StringArgumentType.getString(context, "filename")
                                    )))));
            dispatcher.register(Commands.literal("playlist")
                    // /playlist list
                    .then(Commands.literal("list")
                            .executes(context -> handlePlaylistList(context.getSource())))
                    // /playlist create <name>
                    .then(Commands.literal("create")
                            .then(Commands.argument("name", StringArgumentType.string())
                                    .executes(context -> handlePlaylistCreate(context.getSource(), StringArgumentType.getString(context, "name")))))
                    // /playlist delete <name>
                    .then(Commands.literal("delete")
                            .then(Commands.argument("name", StringArgumentType.string())
                                    .executes(context -> handlePlaylistDelete(context.getSource(), StringArgumentType.getString(context, "name")))))
                    // /playlist show <name>
                    .then(Commands.literal("show")
                            .then(Commands.argument("name", StringArgumentType.string())
                                    .executes(context -> handlePlaylistShow(context.getSource(), StringArgumentType.getString(context, "name")))))
                    // /playlist play <name>
                    .then(Commands.literal("play")
                            .then(Commands.argument("name", StringArgumentType.string())
                                    .executes(context -> handlePlaylistPlay(context.getSource(), StringArgumentType.getString(context, "name")))))
                    // /playlist add <playlistName> <songName>
                    .then(Commands.literal("add")
                            .then(Commands.argument("playlistName", StringArgumentType.string())
                                    .then(Commands.argument("songName", StringArgumentType.greedyString())
                                            .executes(context -> handlePlaylistAddSong(
                                                    context.getSource(),
                                                    StringArgumentType.getString(context, "playlistName"),
                                                    StringArgumentType.getString(context, "songName")
                                            )))))
                    // /playlist remove <playlistName> <songName>
                    .then(Commands.literal("remove")
                            .then(Commands.argument("playlistName", StringArgumentType.string())
                                    .then(Commands.argument("songName", StringArgumentType.greedyString())
                                            .executes(context -> handlePlaylistRemoveSong(
                                                    context.getSource(),
                                                    StringArgumentType.getString(context, "playlistName"),
                                                    StringArgumentType.getString(context, "songName")
                                            )))))
            );
            dispatcher.register(Commands.literal("calc")
                    .then(Commands.argument("expression", StringArgumentType.greedyString()) // 讀取後面整串算式
                            .executes(context -> {
                                String expr = StringArgumentType.getString(context, "expression");
                                return executeCalculator(context.getSource(), expr);
                            }))
                    .executes(context -> {
                        context.getSource().sendSuccess(() -> Component.literal("§c[計算機] 請輸入要計算的算式！例如: /calc det({{1,2},{3,4}})"), false);
                        return 0;
                    }));
            dispatcher.register(Commands.literal("next")
                    .executes(context -> handleNextSong(context.getSource())));
        });
    }

    private static int executeCalculator(CommandSourceStack source, String expression) {
        source.sendSuccess(() -> Component.literal("§7[計算機] 正在連線 WolframAlpha 運算中..."), false);

        WolframService.evaluate(expression)
                .thenAccept(result -> {
                    source.getServer().execute(() -> {
                        source.sendSuccess(() -> Component.literal("§b[計算機] 題目：§f" + expression), false);
                        source.sendSuccess(() -> Component.literal("§a[計算機] 答案：§e" + result), false);

                        ServerPlayer player = requirePlayer(source);
                        if (player != null) {
                            player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8F, 1.5F);
                        }
                    });
                })
                .exceptionally(ex -> {
                    source.getServer().execute(() -> {
                        String errorMsg = ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
                        source.sendSuccess(() -> Component.literal("§c[計算機] 計算失敗：" + errorMsg), false);
                    });
                    return null;
                });

        return 1;
    }

    private static int listMusic(CommandSourceStack source) {
        List<String> files = MusicPlayerService.getMusicList();
        if (files.isEmpty()) {
            send(source, "§c[Music] 資料夾內目前沒有音樂！請放入檔案到遊戲目錄下的 §eexam_review_music §c資料夾。");
            return 1;
        }
        send(source, "§e偵測到可播放的外部音樂：");
        for (String file : files) {
            send(source, " §7• §b" + file);
        }
        send(source, "§a輸入 §e/playmusic play <檔名> §a即可播放！");
        return 1;
    }

    private static int playMusic(CommandSourceStack source, String filename) {
        send(source, "§7[Music] 嘗試載入並播放：" + filename + " ...");
        // 啟動獨立執行緒播放，才不會讓遊戲畫面凍結卡死
        Thread musicThread = new Thread(() -> {
            try {
                MusicPlayerService.playMusic(filename);
                send(source, "§a▶ 正在播放外部音樂：§e" + filename);
            } catch (Exception e) {
                send(source, "§c[Music] 播放失敗！建議使用標準的 §e.wav §c格式。錯誤原因：" + e.getMessage());
            }
        });
        musicThread.start();
        return 1;
    }

    private static int stopMusic(CommandSourceStack source) {
        MusicPlayerService.stopMusic();
        send(source, "§6⏹ 已停止播放當前音樂。");
        return 1;
    }

    private static int changeVolume(CommandSourceStack source, float level) {
        MusicPlayerService.setVolume(level);
        String status = level <= -35.0f ? "接近靜音" : (level < 0.0f ? "小聲" : (level == 0.0f ? "原音量" : "放大"));
        send(source, "§a[Music] 音量調整為：§e" + level + " dB §7(" + status + ")");
        return 1;
    }

    private static int handlePlaylistList(CommandSourceStack source) {
        List<String> lists = PlaylistConfig.getPlaylists();
        if (lists.isEmpty()) {
            send(source, "§c[歌單] 目前沒有任何播放清單。請輸入 §e/playlist create <名稱> §c來建立！");
            return 1;
        }
        send(source, "§e當前所有播放清單：");
        for (String name : lists) {
            int count = PlaylistConfig.getSongs(name).size();
            send(source, " §7• §b" + name + " §7(" + count + " 首歌曲)");
        }
        return 1;
    }

    private static int handlePlaylistCreate(CommandSourceStack source, String name) {
        if (PlaylistConfig.createPlaylist(name)) {
            send(source, "§a成功建立播放清單：§e" + name);
        } else {
            send(source, "§c[歌單] 建立失敗，名稱 §e" + name + " §c已經存在。");
        }
        return 1;
    }

    private static int handlePlaylistDelete(CommandSourceStack source, String name) {
        if (PlaylistConfig.deletePlaylist(name)) {
            send(source, "§6⏹ 已刪除播放清單：§e" + name);
        } else {
            send(source, "§c[歌單] 刪除失敗，找不到名為 §e" + name + " §c的播放清單。");
        }
        return 1;
    }

    private static int handlePlaylistShow(CommandSourceStack source, String name) {
        List<String> songs = PlaylistConfig.getSongs(name);
        if (songs == null) {
            send(source, "§c[歌單] 找不到該播放清單。");
            return 1;
        }
        if (songs.isEmpty()) {
            send(source, "§e歌單 §b" + name + " §e目前是空的。輸入 §e/playlist add " + name + " <檔名> §e來塞入音樂！");
            return 1;
        }
        send(source, "§e歌單 §b" + name + " §e的歌曲清單：");
        for (int i = 0; i < songs.size(); i++) {
            send(source, String.format(" §7%d. §f%s", (i + 1), songs.get(i)));
        }
        return 1;
    }

    private static int handlePlaylistAddSong(CommandSourceStack source, String playlistName, String songName) {
        String finalSongName = songName.trim();
        if (!finalSongName.toLowerCase().endsWith(".wav")) {
            finalSongName += ".wav";
        }

        List<String> availableFiles = MusicPlayerService.getMusicList();
        if (!availableFiles.contains(finalSongName)) {
            send(source, "§c[歌單] 找不到該音樂檔案！請確保 §e" + finalSongName + " §c存在於 exam_review_music 資料夾中。");
            return 1;
        }
        if (PlaylistConfig.addSong(playlistName, finalSongName)) {
            send(source, "§a已成功將 §f" + finalSongName + " §a加入到歌單 §e" + playlistName + "§a！");
        } else {
            send(source, "§c[歌單] 新增失敗，可能歌單不存在，或者該歌曲早已在清單中。");
        }
        return 1;
    }

    private static int handlePlaylistRemoveSong(CommandSourceStack source, String playlistName, String songName) {
        String finalSongName = songName.trim();
        if (!finalSongName.toLowerCase().endsWith(".wav")) {
            finalSongName += ".wav";
        }

        if (PlaylistConfig.removeSong(playlistName, finalSongName)) {
            send(source, "§6已將 §f" + finalSongName + " §6從歌單 §e" + playlistName + " §6中移除。");
        } else {
            send(source, "§c[歌單] 移除失敗，請檢查歌單名稱或歌曲檔名是否正確。");
        }
        return 1;
    }

    private static int handlePlaylistPlay(CommandSourceStack source, String name) {
        List<String> songs = PlaylistConfig.getSongs(name);
        if (songs == null || songs.isEmpty()) {
            send(source, "§c[歌單] 歌單不存在或裡面沒有歌曲，無法播放。");
            return 1;
        }

        CURRENT_PLAYLIST_SONGS = new ArrayList<>(songs);
        CURRENT_PLAYLIST_INDEX = 0;
        IS_PLAYING_PLAYLIST = true;

        send(source, "§d▶ 開始串流播放整張歌單：「§e" + name + "§d」...");

        Thread playlistThread = new Thread(() -> {
            try {
                while (IS_PLAYING_PLAYLIST && CURRENT_PLAYLIST_SONGS != null && CURRENT_PLAYLIST_INDEX < CURRENT_PLAYLIST_SONGS.size()) {
                    String song = CURRENT_PLAYLIST_SONGS.get(CURRENT_PLAYLIST_INDEX);
                    send(source, "§a正在播放：§f" + song);
                    MusicPlayerService.playMusic(song);
                    Thread.sleep(200);
                    while (MusicPlayerService.isPlaying() && IS_PLAYING_PLAYLIST) {
                        Thread.sleep(200);
                    }

                    if (!IS_PLAYING_PLAYLIST) break;
                    CURRENT_PLAYLIST_INDEX++;
                }

                if (IS_PLAYING_PLAYLIST) {
                    send(source, "§b歌單「" + name + "」已全部播放完畢！");
                }
                clearPlaylistState();
            } catch (Exception e) {
                send(source, "§c[歌單播放異常]：" + e.getMessage());
                clearPlaylistState();
            }
        });
        playlistThread.start();
        return 1;
    }

    private static int handleNextSong(CommandSourceStack source) {
        if (!IS_PLAYING_PLAYLIST || CURRENT_PLAYLIST_SONGS == null || CURRENT_PLAYLIST_INDEX == -1) {
            send(source, "§c[Music] 目前沒有正在播放的歌單序列，無法切換。");
            return 1;
        }

        if (CURRENT_PLAYLIST_INDEX >= CURRENT_PLAYLIST_SONGS.size() - 1) {
            send(source, "§c[Music] 這已經是歌單的最後一首歌了！");
            return 1;
        }

        send(source, "§6⏭ 正在切換下一首歌曲...");
        MusicPlayerService.stopMusic();
        return 1;
    }

    private static void clearPlaylistState() {
        CURRENT_PLAYLIST_SONGS = null;
        CURRENT_PLAYLIST_INDEX = -1;
        IS_PLAYING_PLAYLIST = false;
    }

    private static int queryWeather(CommandSourceStack source, String city) {
        send(source, "§7[Weather] 正在連線查詢 " + city + " 的天氣資訊，請稍候...");

        WeatherService.fetchWeather(city).thenAccept(result -> {
            StringBuilder sb = new StringBuilder();
            sb.append("§b╔════════════════════════════════╗\n");
            sb.append(String.format("  §e氣象觀測站 - 城市：§f%s\n", result.cityName));
            sb.append("§b╠════════════════════════════════╣\n");
            sb.append(String.format("  §6[當前天氣] §f%s\n", result.currentDescription));
            sb.append(String.format("  §6[當前氣溫] §a%.1f°C\n", result.currentTemp));
            sb.append(String.format("  §6[環境濕度] §7%d%%\n", result.currentHumidity));
            sb.append("§b╠════════════════════════════════╣\n");
            sb.append("  §d未來幾日氣報預測：\n");

            for (WeatherService.ForecastData f : result.forecasts) {
                sb.append(String.format("  §7• %s §e| §f%.1f°C §e| §b%s\n", f.dateTime, f.temp, f.description));
            }
            sb.append("§b╚════════════════════════════════╝");

            source.getServer().execute(() -> {
                send(source, sb.toString());
                ServerPlayer player = requirePlayer(source);
                if (player != null) {
                    player.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.0F, 1.0F);
                }
            });
        }).exceptionally(ex -> {
            source.getServer().execute(() -> {
                send(source, "§c[Weather] 查詢失敗：" + ex.getCause().getMessage());
            });
            return null;
        });

        return 1;
    }

    private static int startExam(CommandSourceStack source) {
        ServerPlayer player = requirePlayer(source);
        if (player == null) {
            return 0;
        }

        List<Question> selected = new ArrayList<>();
        selected.addAll(pickQuestions("single", 2));
        selected.addAll(pickQuestions("multiple", 2));
        selected.addAll(pickQuestions("math", 2));
        Collections.shuffle(selected, RANDOM);

        if (selected.size() < 6) {
            send(source, "§c[Exam] 題庫數量不足，無法開始測驗。需要單選、多選、計算各 2 題。");
            return 0;
        }

        ExamSession session = new ExamSession(selected);
        SESSIONS.put(player.getUUID(), session);

        player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0F, 0.8F);

        send(source, "§e★§6---------------------------------------------§e★");
        send(source, "  §b學測數 A 複習開始！共 6 題：單選 2 題、多選 2 題、計算 2 題。");
        send(source, "§e★§6---------------------------------------------§e★");

        showCurrentQuestion(source, session);
        return 1;
    }

    private static int answerQuestion(CommandSourceStack source, String rawAnswer) {
        ServerPlayer player = requirePlayer(source);
        if (player == null) {
            return 0;
        }

        ExamSession session = SESSIONS.get(player.getUUID());
        if (session == null || session.isFinished()) {
            send(source, "§c[Exam] 目前沒有進行中的複習。輸入 §e/exam §c開始。");
            return 0;
        }

        Question question = session.currentQuestion();
        String submitted = normalizeAnswer(rawAnswer, question.type);
        String correct = normalizeAnswer(question.answer, question.type);

        if (submitted.equals(correct)) {
            session.correctCount++;
            player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F, 1.2F);
            send(source, "  §a答對了！太厲害了！");
        } else {
            player.playSound(SoundEvents.VILLAGER_NO, 1.0F, 1.0F);
            send(source, "  §c答錯了... 正確答案是：§e" + question.answer);
        }

        session.questionIndex++;
        if (session.isFinished()) {
            send(source, "§e★§6---------------------------------------------§e★");
            send(source, "  §b複習結束！您的最終成績：");

            String scoreColor = session.correctCount >= 4 ? "§a" : (session.correctCount >= 2 ? "§e" : "§c");
            send(source, "  §f總結：答對了 " + scoreColor + session.correctCount + " §f/ §7" + session.questions.size() + " §f題。");

            if (session.correctCount == session.questions.size()) {
                player.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
                send(source, "  §d滿分！太神啦，學測數A滿級分非你莫屬！");
            } else {
                player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0F, 1.0F);
                send(source, "  §6繼續保持，加油！");
            }
            send(source, "§e★§6---------------------------------------------§e★");

            SESSIONS.remove(player.getUUID());
        } else {
            showCurrentQuestion(source, session);
        }

        return 1;
    }

    private static void showCurrentQuestion(CommandSourceStack source, ExamSession session) {
        Question question = session.currentQuestion();
        String typeName = switch (question.type) {
            case "single" -> "§b單選題§r";
            case "multiple" -> "§d多選題§r";
            case "math" -> "§a計算題§r";
            default -> question.type;
        };

        int number = session.questionIndex + 1;
        send(source, "");
        send(source, "§7[第 " + number + " / " + session.questions.size() + " 題] 類型：" + typeName + "  §e單元：" + question.topic);
        send(source, "§f" + question.question);

        if (question.options != null && !question.options.isEmpty()) {
            send(source, "§b選項：");
            for (String option : question.options) {
                send(source, "  §7" + option);
            }
        }

        if ("multiple".equals(question.type)) {
            send(source, "§5(多選題請將答案字母連在一起輸入，例如: ABC)");
        }
        send(source, "§a請輸入 §e/answer <答案> §a來作答。");
    }

    private static List<Question> pickQuestions(String type, int count) {
        List<Question> typedQuestions = QUESTIONS.stream()
                .filter(question -> type.equals(question.type))
                .collect(Collectors.toCollection(ArrayList::new));
        Collections.shuffle(typedQuestions, RANDOM);
        return typedQuestions.subList(0, Math.min(count, typedQuestions.size()));
    }

    private static String normalizeAnswer(String answer, String type) {
        if (answer == null) {
            return "";
        }

        String normalized = answer.trim().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (!"multiple".equals(type)) {
            return normalized;
        }

        Set<Character> uniqueLetters = new HashSet<>();
        for (char character : normalized.toCharArray()) {
            if (character >= 'A' && character <= 'Z') {
                uniqueLetters.add(character);
            }
        }

        return uniqueLetters.stream()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining());
    }

    private static ServerPlayer requirePlayer(CommandSourceStack source) {
        Entity entity = source.getEntity();
        if (entity instanceof ServerPlayer player) {
            return player;
        }

        send(source, "這個指令只能由玩家使用。");
        return null;
    }

    private static void send(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
    }

    private static List<Question> loadQuestions() {
        try (InputStream stream = ExamReviewMod.class.getResourceAsStream("/math_db.json")) {
            Objects.requireNonNull(stream, "找不到 math_db.json");
            Type type = new TypeToken<List<Question>>() {
            }.getType();
            return GSON.fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), type);
        } catch (Exception exception) {
            throw new IllegalStateException("無法讀取 math_db.json 題庫", exception);
        }
    }

    private static class ExamSession {
        private final List<Question> questions;
        private int questionIndex;
        private int correctCount;

        private ExamSession(List<Question> questions) {
            this.questions = questions;
        }

        private Question currentQuestion() {
            return questions.get(questionIndex);
        }

        private boolean isFinished() {
            return questionIndex >= questions.size();
        }
    }

    private static class Question {
        private String id;
        private String type;
        private String topic;
        private String question;
        private List<String> options;
        private String answer;
    }
}
