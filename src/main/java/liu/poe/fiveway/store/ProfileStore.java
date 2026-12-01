package liu.poe.fiveway.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import liu.poe.fiveway.config.AppConfig;
import liu.poe.fiveway.config.AppPaths;
import liu.poe.fiveway.model.Settings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

/**
 * 設定檔 (profile) 清單持久化：<code>data/config/profiles.json</code>。
 * <p>
 * 每個設定檔是一份完整的腳本設定 (不含視窗位置/大小、語言、透明度、置頂，見
 * {@link Settings#copyForProfile()})。目前使用中的設定檔 (active) 會隨著使用者的每次修改熱更新。
 * 寫入採 150ms 防抖 (透明度滑桿這類高頻變動不會造成大量 IO)。
 */
public class ProfileStore {
    private static final Logger log = LoggerFactory.getLogger(ProfileStore.class);

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    private static final long DEBOUNCE_MS = 150;

    /** 名稱驗證結果 (i18n key；null 代表通過) */
    public static final String ERR_EMPTY = "profile.err.empty";
    public static final String ERR_TOO_LONG = "profile.err.tooLong";
    public static final String ERR_DUPLICATE = "profile.err.duplicate";

    public static class Profile {
        public String name;
        public Settings settings;
    }

    public static class Data {
        public String active;
        public List<Profile> profiles = new ArrayList<>();
    }

    private final Path file = AppPaths.profilesFile();
    private final ScheduledExecutorService writer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "profile-writer");
        t.setDaemon(true);
        return t;
    });

    private Data data = new Data();
    private boolean writePending = false;

    /** 讀取設定檔清單；回傳是否至少有一個可用的設定檔 */
    public synchronized boolean load() {
        data = new Data();
        try {
            if (Files.exists(file)) {
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                Data d = GSON.fromJson(raw, Data.class);
                if (d != null && d.profiles != null) {
                    Set<String> seen = new HashSet<>();
                    for (Profile p : d.profiles) {
                        if (p == null || p.name == null || p.name.isBlank() || p.settings == null) continue;
                        if (!seen.add(p.name.toLowerCase())) continue;
                        p.settings.normalize();
                        data.profiles.add(p);
                        if (data.profiles.size() >= AppConfig.MAX_PROFILES) break;
                    }
                    data.active = d.active;
                }
                log.info("[profile] 已載入設定檔清單：{} 個 ({})", data.profiles.size(), file);
            }
        } catch (Exception e) {
            log.error("[profile] 讀取設定檔清單失敗", e);
            data = new Data();
        }
        if (!data.profiles.isEmpty() && indexOf(data.active) < 0) {
            data.active = data.profiles.get(0).name;
        }
        return !data.profiles.isEmpty();
    }

    // ── 查詢 ───────────────────────────────────────────────────────────
    public synchronized List<String> names() {
        List<String> out = new ArrayList<>();
        for (Profile p : data.profiles) out.add(p.name);
        return out;
    }

    public synchronized String active() {
        return data.active;
    }

    public synchronized int count() {
        return data.profiles.size();
    }

    public synchronized boolean exists(String name) {
        return indexOf(name) >= 0;
    }

    /** 回傳儲存中的設定 (請勿直接修改)；不存在回傳 null */
    public synchronized Settings settingsOf(String name) {
        int i = indexOf(name);
        return i < 0 ? null : data.profiles.get(i).settings;
    }

    /** 產生下一個未使用的預設名稱：設定1 存在則 設定2，以此類推 */
    public synchronized String nextDefaultName(IntFunction<String> namer) {
        for (int n = 1; n <= AppConfig.MAX_PROFILES + 1; n++) {
            String name = namer.apply(n);
            if (indexOf(name) < 0) return name;
        }
        return namer.apply(AppConfig.MAX_PROFILES + 2);
    }

    /**
     * 驗證設定檔名稱 (呼叫端應先 trim)。
     *
     * @param except 重新命名時排除自己 (可為 null)
     * @return 錯誤訊息的 i18n key；通過回傳 null
     */
    public synchronized String validateName(String name, String except) {
        if (name == null || name.isBlank()) return ERR_EMPTY;
        if (name.length() > AppConfig.PROFILE_NAME_MAX) return ERR_TOO_LONG;
        int i = indexOf(name);
        if (i >= 0 && !(except != null && data.profiles.get(i).name.equals(except))) return ERR_DUPLICATE;
        return null;
    }

    // ── 修改 ───────────────────────────────────────────────────────────
    public synchronized void add(String name, Settings settings) {
        Profile p = new Profile();
        p.name = name;
        p.settings = settings;
        data.profiles.add(p);
        scheduleSave();
    }

    public synchronized void setActive(String name) {
        if (indexOf(name) < 0) return;
        data.active = name;
        scheduleSave();
    }

    public synchronized void remove(String name) {
        int i = indexOf(name);
        if (i < 0) return;
        data.profiles.remove(i);
        scheduleSave();
    }

    /**
     * 調整順序：把設定檔移到指定位置 (0 起算，超出範圍會被限制在頭/尾)。
     *
     * @return 順序是否有改變
     */
    public synchronized boolean move(String name, int toIndex) {
        int from = indexOf(name);
        if (from < 0) return false;
        int to = Math.max(0, Math.min(toIndex, data.profiles.size() - 1));
        if (from == to) return false;
        data.profiles.add(to, data.profiles.remove(from));
        scheduleSave();
        return true;
    }

    public synchronized void rename(String oldName, String newName) {
        int i = indexOf(oldName);
        if (i < 0) return;
        data.profiles.get(i).name = newName;
        if (oldName.equals(data.active)) data.active = newName;
        scheduleSave();
    }

    /** 熱更新：把目前設定寫回使用中的設定檔 */
    public synchronized void syncActive(Settings live) {
        int i = indexOf(data.active);
        if (i < 0) return;
        data.profiles.get(i).settings = live.copyForProfile();
        scheduleSave();
    }

    // ── 寫入 ───────────────────────────────────────────────────────────
    private void scheduleSave() {
        if (writePending) return;
        writePending = true;
        writer.schedule(this::flushNow, DEBOUNCE_MS, TimeUnit.MILLISECONDS);
    }

    /** 立即寫入 (排程到期、或程式結束前呼叫) */
    public synchronized void flushNow() {
        writePending = false;
        if (data.profiles.isEmpty()) return;
        try {
            Files.createDirectories(file.getParent());
            // 先寫暫存檔再取代，避免寫到一半當機造成設定檔清單損毀
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            log.debug("[profile] 設定檔清單已寫入：{}", file);
        } catch (IOException e) {
            log.error("[profile] 寫入設定檔清單失敗", e);
        }
    }

    private int indexOf(String name) {
        if (name == null) return -1;
        for (int i = 0; i < data.profiles.size(); i++) {
            if (data.profiles.get(i).name.equalsIgnoreCase(name)) return i;
        }
        return -1;
    }
}
