package tw.liuouo.examreview;

import net.fabricmc.loader.api.FabricLoader;

import javax.sound.sampled.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MusicPlayerService {
    private static final File MUSIC_DIR = new File(FabricLoader.getInstance().getGameDir().toFile(), "exam_review_music");
    private static Clip currentClip = null;
    private static float currentVolume = 0.0f;

    public static void init() {
        if (!MUSIC_DIR.exists()) {
            if (MUSIC_DIR.mkdirs()) {
                System.out.println("[MusicPlayer] 成功建立音樂資料夾：" + MUSIC_DIR.getAbsolutePath());
            }
        }
    }

    public static List<String> getMusicList() {
        List<String> musicFiles = new ArrayList<>();
        if (MUSIC_DIR.exists() && MUSIC_DIR.isDirectory()) {
            File[] files = MUSIC_DIR.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile()) {
                        musicFiles.add(file.getName());
                    }
                }
            }
        }
        return musicFiles;
    }

    public static synchronized void playMusic(String fileName) throws Exception {
        stopMusic();

        String targetName = fileName;
        if (!targetName.toLowerCase().endsWith(".wav") && !targetName.toLowerCase().endsWith(".mp3")) {
            targetName += ".wav";
        }

        File musicFile = new File(MUSIC_DIR, targetName);
        if (!musicFile.exists()) {
            throw new IllegalArgumentException("找不到該檔案！請確認 \"" + targetName + "\" 是否在 exam_review_music 資料夾中。");
        }

        AudioInputStream audioStream = AudioSystem.getAudioInputStream(musicFile);
        AudioFormat baseFormat = audioStream.getFormat();

        AudioFormat targetFormat = new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                baseFormat.getSampleRate(),
                16,
                baseFormat.getChannels(),
                baseFormat.getChannels() * 2,
                baseFormat.getSampleRate(),
                false
        );

        AudioInputStream decodedStream = AudioSystem.getAudioInputStream(targetFormat, audioStream);

        DataLine.Info info = new DataLine.Info(Clip.class, targetFormat);
        currentClip = (Clip) AudioSystem.getLine(info);
        currentClip.open(decodedStream);

        setClipVolume(currentVolume);

        currentClip.start();
    }

    public static synchronized void stopMusic() {
        if (currentClip != null) {
            try {
                if (currentClip.isRunning()) {
                    currentClip.stop();
                }
            } catch (Exception ignored) {}
            try {
                currentClip.close();
            } catch (Exception ignored) {}
            currentClip = null;
        }
    }

    public static synchronized boolean isPlaying() {
        return currentClip != null && currentClip.isRunning();
    }

    public static synchronized void setVolume(float volume) {
        currentVolume = volume;
        if (currentClip != null && currentClip.isOpen()) {
            setClipVolume(volume);
        }
    }

    private static void setClipVolume(float volume) {
        if (currentClip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            FloatControl gainControl = (FloatControl) currentClip.getControl(FloatControl.Type.MASTER_GAIN);
            float max = gainControl.getMaximum();
            float min = gainControl.getMinimum();
            float target = Math.max(min, Math.min(max, volume));
            gainControl.setValue(target);
        }
    }
}