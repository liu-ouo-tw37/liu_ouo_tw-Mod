package tw.liuouo.examreview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PlaylistConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File FILE = new File(FabricLoader.getInstance().getConfigDir().toFile(), "exam_review_playlists.json");

    private static Map<String, List<String>> playlists = new HashMap<>();

    public static void load() {
        if (!FILE.exists()) {
            playlists = new HashMap<>();
            save();
            return;
        }
        try (FileReader reader = new FileReader(FILE)) {
            Type type = new TypeToken<Map<String, List<String>>>() {}.getType();
            playlists = GSON.fromJson(reader, type);
            if (playlists == null) playlists = new HashMap<>();
        } catch (Exception e) {
            playlists = new HashMap<>();
        }
    }

    public static void save() {
        try (FileWriter writer = new FileWriter(FILE)) {
            GSON.toJson(playlists, writer);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static boolean createPlaylist(String name) {
        if (playlists.containsKey(name)) return false;
        playlists.put(name, new ArrayList<>());
        save();
        return true;
    }

    public static boolean deletePlaylist(String name) {
        if (!playlists.containsKey(name)) return false;
        playlists.remove(name);
        save();
        return true;
    }

    public static List<String> getPlaylists() {
        return new ArrayList<>(playlists.keySet());
    }

    public static List<String> getSongs(String name) {
        return playlists.get(name);
    }

    public static boolean addSong(String playlistName, String songName) {
        List<String> songs = playlists.get(playlistName);
        if (songs == null || songs.contains(songName)) return false;
        songs.add(songName);
        save();
        return true;
    }

    public static boolean removeSong(String playlistName, String songName) {
        List<String> songs = playlists.get(playlistName);
        if (songs == null || !songs.contains(songName)) return false;
        songs.remove(songName);
        save();
        return true;
    }
}
