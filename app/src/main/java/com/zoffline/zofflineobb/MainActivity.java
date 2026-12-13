package com.zoffline.zofflineobb;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import android.Manifest;
import android.content.Intent;
import android.graphics.Color;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Looper;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;


import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileFilter;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.Writer;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static android.os.Build.VERSION.SDK_INT;
import static android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION;

public class MainActivity extends AppCompatActivity {

    /** 命中的 OBB 是否不在标准 Android/obb 目录（华为等机型只能操作外部目录时） */
    private boolean obbOutsideStandardDir = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Android 15+ (targetSdk 35+) enforces edge-to-edge; handle the window insets explicitly.
        // The whole UI is dark, so the system bar icons are always forced to light.
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        View content = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /**
     * Opens a system settings screen without ever crashing the app: first the app-specific screen,
     * then a generic one, and finally the app details page. Some ROMs don't resolve every intent.
     */
    private void openPermissionScreen(String appSpecificAction, String genericAction) {
        Uri packageUri = Uri.parse("package:" + getPackageName());
        try {
            startActivity(new Intent(appSpecificAction, packageUri));
            return;
        } catch (Exception e) {
            addInfo("无法打开本应用的专属设置页面：" + e);
        }
        try {
            startActivity(new Intent(genericAction));
            return;
        } catch (Exception e) {
            addInfo("无法打开通用设置页面：" + e);
        }
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
        } catch (Exception e) {
            addInfo("无法打开任何设置页面，请在系统设置中手动为本应用授予所需权限。");
        }
    }

    private void setStatus(int textRes) {
        runOnUiThread(() -> {
            TextView status = findViewById(R.id.status_text);
            if (status != null) status.setText(textRes);
        });
    }

    private void setButtonEnabled(boolean enabled) {
        runOnUiThread(() -> {
            Button b = findViewById(R.id.patch_obb);
            if (b != null) b.setEnabled(enabled);
            setStatus(enabled ? R.string.status_ready : R.string.status_running);
        });
    }

    /** 所有可能存放 Android/obb 的存储根目录：内置存储、SD 卡、以及各挂载卷 */
    private List<File> candidateStorageRoots() {
        List<File> raw = new ArrayList<>();
        raw.add(Environment.getExternalStorageDirectory());
        raw.add(new File("/sdcard"));
        raw.add(new File("/storage/emulated/0"));
        raw.add(new File("/storage/self/primary"));
        // 多用户 / 应用分身 / 隐私空间会落在 /storage/emulated/<userId>
        for (int i = 0; i <= 9; i++) {
            raw.add(new File("/storage/emulated/" + i));
        }
        raw.add(new File("/storage/emulated/999"));
        try {
            File[] dirs = getExternalFilesDirs(null);
            if (dirs != null) {
                for (File d : dirs) {
                    if (d == null) continue;
                    String p = d.getAbsolutePath();
                    int i = p.indexOf("/Android/");
                    if (i > 0) raw.add(new File(p.substring(0, i)));
                }
            }
        } catch (Exception ignored) {
        }
        if (SDK_INT >= 30) {
            try {
                StorageManager sm = (StorageManager) getSystemService(STORAGE_SERVICE);
                if (sm != null) {
                    for (StorageVolume v : sm.getStorageVolumes()) {
                        File dir = v.getDirectory();
                        if (dir != null) raw.add(dir);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<File> roots = new ArrayList<>();
        for (File f : raw) {
            if (f == null) continue;
            String key;
            try {
                key = f.getCanonicalPath();
            } catch (IOException e) {
                key = f.getAbsolutePath();
            }
            if (seen.add(key)) roots.add(f);
        }
        return roots;
    }

    /**
     * 在多个存储卷里查找 Zwift 的 OBB：先按标准路径 Android/obb/com.zwift.zwiftgame 找，
     * 找不到再在 Android/obb 下扫所有名字含 zwift 的文件夹。全部失败时输出诊断信息。
     */
    private File findObbFile() {
        final String PKG = "com.zwift.zwiftgame";
        List<File> roots = candidateStorageRoots();
        List<File> found = new ArrayList<>();

        for (File root : roots) {
            File dir = new File(new File(new File(root, "Android"), "obb"), PKG);
            File[] list = dir.listFiles();
            if (list == null) continue;
            for (File f : list) {
                if (f.isFile() && f.getName().toLowerCase().endsWith(".obb")) found.add(f);
            }
        }

        if (found.isEmpty()) {
            for (File root : roots) {
                File obbRoot = new File(new File(root, "Android"), "obb");
                File[] dirs = obbRoot.listFiles();
                if (dirs == null) continue;
                for (File d : dirs) {
                    if (!d.isDirectory() || !d.getName().toLowerCase().contains("zwift")) continue;
                    File[] list = d.listFiles();
                    if (list == null) continue;
                    for (File f : list) {
                        if (f.isFile() && f.getName().toLowerCase().endsWith(".obb")) found.add(f);
                    }
                }
            }
        }

        if (found.isEmpty()) {
            // 兜底：华为 / 荣耀等机型禁止第三方应用读取 Android/obb，
            // 用户可以把 OBB 手工拷到「下载」等可见目录，这里一并查找
            List<File> extras = new ArrayList<>();
            try {
                extras.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
            } catch (Exception ignored) {
            }
            extras.add(new File("/sdcard/Download"));
            extras.add(new File("/sdcard/Documents"));
            extras.add(new File("/sdcard/ZwiftObb"));
            for (File dir : extras) {
                File[] list = dir == null ? null : dir.listFiles();
                if (list == null) continue;
                for (File f : list) {
                    if (!f.isFile()) continue;
                    String n = f.getName().toLowerCase();
                    if (n.endsWith(".obb") && n.contains("zwift")) found.add(f);
                }
            }
        }

        if (!found.isEmpty()) {
            LinkedHashMap<String, File> uniq = new LinkedHashMap<>();
            for (File f : found) {
                String key;
                try {
                    key = f.getCanonicalPath();
                } catch (IOException e) {
                    key = f.getAbsolutePath();
                }
                if (!uniq.containsKey(key)) uniq.put(key, f);
            }
            List<File> list = new ArrayList<>(uniq.values());
            File best = list.get(0);
            for (File f : list) {
                addInfo("找到 OBB：" + f.getAbsolutePath() + "（" + f.length() + " 字节）");
                if (f.length() > best.length()) best = f;
            }
            if (list.size() > 1) {
                addInfo("匹配到多个 OBB，使用体积最大的：" + best.getName());
            }
            obbOutsideStandardDir = !best.getAbsolutePath().contains("/Android/obb/");
            if (obbOutsideStandardDir) {
                addInfo("注意：这个 OBB 不在标准 obb 目录中，修补完成后需要用「文件管理」把它拷回 Android/obb/com.zwift.zwiftgame/。");
            }
            return best;
        }

        // 全部找不到：把每个候选目录的状态打出来，方便定位是权限问题还是路径问题
        if (SDK_INT >= 30) {
            addInfo("所有文件访问权限：" + (Environment.isExternalStorageManager() ? "已授予" : "未授予"));
        }
        for (File root : roots) {
            File dir = new File(new File(new File(root, "Android"), "obb"), PKG);
            String status;
            if (!dir.exists()) {
                status = "目录不存在";
            } else if (!dir.isDirectory()) {
                status = "不是文件夹";
            } else {
                File[] list = dir.listFiles();
                if (list == null) {
                    status = "文件夹存在，但被系统阻止读取（权限不足）";
                } else if (list.length == 0) {
                    status = "文件夹是空的";
                } else {
                    StringBuilder sb = new StringBuilder("文件夹内有 " + list.length + " 项：");
                    for (int i = 0; i < list.length && i < 6; i++) {
                        sb.append(list[i].getName()).append("  ");
                    }
                    status = sb.toString();
                }
            }
            addInfo("检查 " + dir.getAbsolutePath() + " → " + status);
        }
        return null;
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    public void patchObb(View view) throws IOException {
        // Runtime storage permissions only exist/matter on Android 9 and 10 (see the manifest)
        if (SDK_INT < 30) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, 1);
        }

        setButtonEnabled(false);

        AssetManager assetManager = this.getAssets();

        if(SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                addInfo("请允许访问所有文件");
                openPermissionScreen(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                setButtonEnabled(true);
                return;
            }
        }

        if(!getPackageManager().canRequestPackageInstalls()) {
            addInfo("请允许本应用安装应用（用于访问 OBB 文件夹）");
            openPermissionScreen(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            setButtonEnabled(true);
            return;
        }

        Thread t1 = new Thread(() -> {
            addInfo("开始处理...");

            addInfo("正在查找文件...");
            File obb_file = findObbFile();

            if(obb_file != null) {

                // The OBB is a regular ZIP file, so it is read directly (no intermediate copy needed)
                long org_size = obb_file.length();
                addInfo("OBB 大小：" + org_size + " 字节");

                //Unzip
                addInfo("正在解压，请耐心等待...");
                String extract_dir = obb_file.getParent() + "/extracted/";
                if (!unzip(obb_file.getPath(), extract_dir)) {
                    addInfo("解压失败，原始 OBB 未被修改。");
                    deleteDirectory(new File(extract_dir));
                    setButtonEnabled(true);
                    return;
                }
                if (!new File(extract_dir + "/dataES").isDirectory()) {
                    addInfo("解压后未找到 dataES 文件夹，原始 OBB 未被修改。");
                    deleteDirectory(new File(extract_dir));
                    setButtonEnabled(true);
                    return;
                }

                //Append the zoffline certificate to the cacert.pem that ships inside the OBB
                addInfo("正在把 zoffline 证书写入 cacert.pem...");
                File cert_dest = new File(extract_dir + "/dataES/cacert.pem");
                if (!cert_dest.isFile()) {
                    addInfo("OBB 内未找到 dataES/cacert.pem，原始 OBB 未被修改。");
                    deleteDirectory(new File(extract_dir));
                    setButtonEnabled(true);
                    return;
                }
                byte[] patched_cacert;
                try {
                    byte[] original_cacert = Files.readAllBytes(cert_dest.toPath());
                    ByteArrayOutputStream cert_bytes = new ByteArrayOutputStream();
                    try (InputStream in = assetManager.open("cert-zwift-com.pem")) {
                        copyFile(in, cert_bytes);
                    }
                    patched_cacert = buildPatchedCacert(original_cacert, cert_bytes.toByteArray());
                    if (patched_cacert == null) {
                        // buildPatchedCacert already explained why
                        deleteDirectory(new File(extract_dir));
                        setButtonEnabled(true);
                        return;
                    }
                    Files.write(cert_dest.toPath(), patched_cacert);
                } catch (IOException e) {
                    addInfo("写入 cacert.pem 时出错：" + e);
                    addInfo("原始 OBB 未被修改。");
                    deleteDirectory(new File(extract_dir));
                    setButtonEnabled(true);
                    return;
                }
                addInfo("新的 cacert.pem 已写入：" + cert_dest.length() + " 字节，SHA-256：" + sha256Hex(cert_dest));

                //Zip folder again
                addInfo("正在重新打包文件夹，这需要一些时间...");
                File new_zip_file = new File(obb_file.getParent(), "zwiftgame_patched.zip");
                if(new_zip_file.exists()) {
                    new_zip_file.delete();
                }
                boolean zipped = zipFolder(extract_dir + "/dataES", new_zip_file.getPath());

                if(!zipped || !new_zip_file.exists() || new_zip_file.length() == 0) {
                    addInfo("生成修改后的压缩包失败，原始 OBB 未被修改。");
                    cleanupTemp(new File(extract_dir), new_zip_file);
                    setButtonEnabled(true);
                    return;
                }

                //Check file sizes
                addInfo("正在检查文件大小...");
                long new_size = new_zip_file.length();
                addInfo("原始 OBB：" + org_size + " 字节，新 ZIP：" + new_size + " 字节");

                if (new_size < org_size / 2) {
                    addInfo("新 ZIP 明显小于原始 OBB，解压可能不完整，原始 OBB 未被修改。");
                    cleanupTemp(new File(extract_dir), new_zip_file);
                    setButtonEnabled(true);
                    return;
                }

                // Make the ZIP exactly as large as the original OBB by inserting zero bytes
                // between the last entry and the central directory.
                long gap = org_size - new_size;
                if (gap < 0) {
                    addInfo("新 ZIP 比原始 OBB 大 " + (-gap) + " 字节，原始 OBB 未被修改。");
                    cleanupTemp(new File(extract_dir), new_zip_file);
                    setButtonEnabled(true);
                    return;
                }
                if (gap > 0) {
                    addInfo("正在填充 ZIP：" + gap + " 字节...");
                    try {
                        if (!padZip(new_zip_file, gap)) {
                            addInfo("无法填充 ZIP（ZIP 结构异常），原始 OBB 未被修改。");
                            cleanupTemp(new File(extract_dir), new_zip_file);
                            setButtonEnabled(true);
                            return;
                        }
                    } catch (IOException e) {
                        addInfo("填充 ZIP 时出错：" + e);
                        addInfo("原始 OBB 未被修改。");
                        cleanupTemp(new File(extract_dir), new_zip_file);
                        setButtonEnabled(true);
                        return;
                    }
                }

                long diff = org_size - new_zip_file.length();
                addInfo("大小差异：" + diff);
                if (diff != 0) {
                    addInfo("文件大小不一致（相差 " + diff + "），原始 OBB 未被修改。");
                    cleanupTemp(new File(extract_dir), new_zip_file);
                    setButtonEnabled(true);
                    return;
                }

                // Make sure the patched ZIP can be opened and really contains the new cacert.pem
                String zipError = verifyCacertInZip(new_zip_file, patched_cacert);
                if (zipError != null) {
                    addInfo("修改后的 ZIP 校验失败：" + zipError);
                    addInfo("原始 OBB 未被修改。");
                    cleanupTemp(new File(extract_dir), new_zip_file);
                    setButtonEnabled(true);
                    return;
                }

                //Replace the OBB with the patched ZIP
                addInfo("正在用修改后的 ZIP 替换 OBB...");
                FileChannel source = null;
                FileChannel destination = null;

                try {
                    source = new FileInputStream(new_zip_file).getChannel();
                    destination = new FileOutputStream(obb_file).getChannel();
                    copyChannel(source, destination);
                } catch (FileNotFoundException e) {
                    addInfo(e.getMessage());
                } catch (IOException e) {
                    addInfo(e.getMessage());
                } finally {
                    if (source != null) {
                        try {
                            source.close();
                        } catch (IOException e) {
                            addInfo(e.getMessage());
                        }
                    }
                    if (destination != null) {
                        try {
                            destination.close();
                        } catch (IOException e) {
                            addInfo(e.getMessage());
                        }
                    }
                }

                if (obb_file.length() != new_zip_file.length()) {
                    addInfo("警告：最终 OBB 大小（" + obb_file.length() + ") 与修改后的 ZIP（" + new_zip_file.length() + ") 不一致。");
                }

                addInfo("正在校验最终 OBB 中的 cacert.pem...");
                String obbError = verifyCacertInZip(obb_file, patched_cacert);
                if (obbError == null) {
                    addInfo("校验通过：OBB 中已包含修改后的 cacert.pem（" + patched_cacert.length + " 字节）。");
                } else {
                    addInfo("校验失败：" + obbError);
                }

                addInfo("正在清理临时文件...");
                cleanupTemp(new File(extract_dir), new_zip_file);

                addInfo("完成！");
                if (obbOutsideStandardDir) {
                    addInfo("最后一步：用「文件管理」把 " + obb_file.getAbsolutePath() + " 复制回");
                    addInfo("/sdcard/Android/obb/com.zwift.zwiftgame/ ，覆盖同名原文件（文件名不要改），然后再启动 Zwift。");
                    addInfo("拷回成功后，可以把下载目录里的副本删掉。");
                }
                setButtonEnabled(true);
                setStatus(R.string.status_done);
            }
            else {
                addInfo("未找到可用的 OBB 文件。");
                addInfo("华为 / 荣耀（HarmonyOS）系统从系统层面禁止第三方应用读取 Android/obb，即使已授予「所有文件访问」也没用。请按下面的方法操作：");
                addInfo("1. 打开系统自带的「文件管理」→ 内部存储 → Android → obb → com.zwift.zwiftgame");
                addInfo("2. 找到 main.xxxx.com.zwift.zwiftgame.obb，长按 → 复制 → 粘贴到「下载 / Download」目录");
                addInfo("3. 回到本应用，再点「开始修补 OBB」，会自动找到下载目录里的文件并修补");
                addInfo("4. 修补完成后，用「文件管理」把这个文件复制回 Android/obb/com.zwift.zwiftgame/，覆盖原文件");
                addInfo("其他机型如果只是权限没生效：请把本应用从最近任务里划掉再重新打开，并确认「所有文件访问」已打开。");
                setButtonEnabled(true);
            }
        });
        t1.start();
    }

    public void addInfo(String text) {
        runOnUiThread(() -> {
            TextView info = findViewById(R.id.textView);
            info.setText(info.getText() + "\r\n" + text);
            // scroll the log to the last line
            ScrollView sv = findViewById(R.id.scroll_view);
            if (sv != null) {
                sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
            }
        });
        // Only pause off the main thread (this used to freeze the UI)
        if (Looper.myLooper() != Looper.getMainLooper()) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public void copyFile(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[1024];
        int read;
        while((read = in.read(buffer)) != -1){
            out.write(buffer, 0, read);
        }
    }

    public boolean unzip(String _zipFile, String _targetLocation) {
        //create target location folder if not exist
        dirChecker(_targetLocation);

        int fileCount = 0;
        long byteCount = 0;
        try (ZipInputStream zin = new ZipInputStream(new BufferedInputStream(new FileInputStream(_zipFile)))) {
            String targetCanonical = new File(_targetLocation).getCanonicalPath() + File.separator;
            ZipEntry ze;
            byte[] buffer = new byte[8192];
            while ((ze = zin.getNextEntry()) != null) {
                File out = new File(_targetLocation + ze.getName());
                if (!out.getCanonicalPath().startsWith(targetCanonical)) {
                    throw new IOException("无效的条目路径：" + ze.getName());
                }

                //create dir if required while unzipping
                if (ze.isDirectory()) {
                    dirChecker(out.getPath());
                } else {
                    File parent = out.getParentFile();
                    if (parent != null) {
                        dirChecker(parent.getPath());
                    }
                    try (FileOutputStream fout = new FileOutputStream(out)) {
                        for (int c = zin.read(buffer); c != -1; c = zin.read(buffer)) {
                            fout.write(buffer, 0, c);
                            byteCount += c;
                        }
                    }
                    zin.closeEntry();
                    fileCount++;
                }
            }
        } catch (Exception e) {
            addInfo("解压出错：" + e);
            return false;
        }
        addInfo("已解压 " + fileCount + " 个文件（" + byteCount + " 字节）");
        return fileCount > 0;
    }

    private String sha256Hex(File f) {
        try (InputStream in = new FileInputStream(f)) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "unavailable (" + e + ")";
        }
    }

    /**
     * Appends the PEM blocks of the zoffline certificate file to the cacert.pem found in the OBB.
     * Blocks already present in cacert.pem are skipped, and the line endings of cacert.pem are kept.
     * Returns the new cacert.pem content, or null (after logging the reason) if there is nothing to do.
     */
    private byte[] buildPatchedCacert(byte[] existing, byte[] certFile) {
        String existingText = new String(existing, StandardCharsets.ISO_8859_1);
        String certText = new String(certFile, StandardCharsets.ISO_8859_1);
        String eol = existingText.contains("\r\n") ? "\r\n" : "\n";
        String existingCompact = existingText.replaceAll("\\s+", "");

        Matcher m = Pattern.compile("-----BEGIN ([A-Z ]+)-----.*?-----END \\1-----", Pattern.DOTALL).matcher(certText);
        StringBuilder out = new StringBuilder(existingText);
        if (!existingText.endsWith("\n")) {
            out.append(eol);
        }

        int found = 0;
        int added = 0;
        while (m.find()) {
            found++;
            String block = m.group();
            if (existingCompact.contains(block.replaceAll("\\s+", ""))) {
                continue;
            }
            out.append(eol).append(block.replace("\r\n", "\n").replace("\n", eol)).append(eol);
            added++;
        }

        if (found == 0) {
            addInfo("cert-zwift-com.pem（应用内置）中没有 PEM 证书块，原始 OBB 未被修改。");
            return null;
        }
        addInfo("zoffline 证书文件：" + found + " 个 PEM 块，" + added + " 个新增，" + (found - added) + " 个已存在");
        if (added == 0) {
            addInfo("OBB 中已包含 zoffline 证书，无需处理，原始 OBB 未被修改。");
            return null;
        }
        return out.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    /**
     * Grows a ZIP by exactly {@code extra} bytes by inserting zero bytes between the last entry and the
     * central directory, and moving the central directory (and the End Of Central Directory record) forward.
     * Local header offsets stay valid because the padding sits after all entries; only the "offset of start
     * of central directory" field in the EOCD record changes. Returns false if the layout is not the
     * expected one (comment present, ZIP64, gap before the EOCD, ...), in which case nothing is changed.
     */
    private boolean padZip(File zip, long extra) throws IOException {
        if (extra < 0) {
            return false;
        }
        try (RandomAccessFile raf = new RandomAccessFile(zip, "rw")) {
            long len = raf.length();
            if (len < 22) {
                return false;
            }
            byte[] eocd = new byte[22];
            raf.seek(len - 22);
            raf.readFully(eocd);
            // EOCD signature: PK 05 06, and no ZIP comment
            if (eocd[0] != 0x50 || eocd[1] != 0x4b || eocd[2] != 0x05 || eocd[3] != 0x06) {
                return false;
            }
            if (eocd[20] != 0 || eocd[21] != 0) {
                return false;
            }
            int entries = (eocd[10] & 0xFF) | ((eocd[11] & 0xFF) << 8);
            long cdSize = readLe32(eocd, 12);
            long cdOffset = readLe32(eocd, 16);
            // ZIP64 markers: not supported here
            if (entries == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) {
                return false;
            }
            // the central directory must end exactly where the EOCD starts
            if (cdOffset + cdSize != len - 22) {
                return false;
            }
            long newOffset = cdOffset + extra;
            if (newOffset >= 0xFFFFFFFFL) {
                return false;
            }
            long tailLength = len - cdOffset;   // central directory + EOCD
            if (tailLength > 64L * 1024 * 1024) {
                return false;
            }

            byte[] tail = new byte[(int) tailLength];
            raf.seek(cdOffset);
            raf.readFully(tail);
            writeLe32(tail, tail.length - 22 + 16, newOffset);

            // zero padding, then the (updated) central directory + EOCD
            raf.seek(cdOffset);
            byte[] zeros = new byte[64 * 1024];
            long remaining = extra;
            while (remaining > 0) {
                int n = (int) Math.min(zeros.length, remaining);
                raf.write(zeros, 0, n);
                remaining -= n;
            }
            raf.write(tail);
        }
        return true;
    }

    private static long readLe32(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8) | ((b[off + 2] & 0xFFL) << 16) | ((b[off + 3] & 0xFFL) << 24);
    }

    private static void writeLe32(byte[] b, int off, long value) {
        b[off] = (byte) (value & 0xFF);
        b[off + 1] = (byte) ((value >> 8) & 0xFF);
        b[off + 2] = (byte) ((value >> 16) & 0xFF);
        b[off + 3] = (byte) ((value >> 24) & 0xFF);
    }

    /**
     * Opens the ZIP with the platform's own ZIP reader and compares dataES/cacert.pem with the expected bytes.
     * Returns null if everything is fine, otherwise a description of the problem.
     */
    private String verifyCacertInZip(File zip, byte[] expected) {
        try (ZipFile zf = new ZipFile(zip)) {
            ZipEntry entry = zf.getEntry("dataES/cacert.pem");
            if (entry == null) {
                return "未在其中找到 dataES/cacert.pem：" + zip.getName();
            }
            ByteArrayOutputStream actual = new ByteArrayOutputStream();
            try (InputStream in = zf.getInputStream(entry)) {
                copyFile(in, actual);
            }
            if (!java.util.Arrays.equals(expected, actual.toByteArray())) {
                return "其中的 cacert.pem " + zip.getName() + " (" + actual.size() + " 字节）与预期值（" + expected.length + " 字节）";
            }
            return null;
        } catch (Exception e) {
            return "无法读取 " + zip.getName() + ": " + e;
        }
    }

    private void copyChannel(FileChannel source, FileChannel destination) throws IOException {
        long size = source.size();
        long position = 0;
        while (position < size) {
            long n = destination.transferFrom(source, position, size - position);
            if (n <= 0) {
                break;
            }
            position += n;
        }
    }

    private void cleanupTemp(File extractDir, File... files) {
        for (File f : files) {
            if (f != null && f.exists()) {
                f.delete();
            }
        }
        deleteDirectory(extractDir);
    }

    private void dirChecker(String path) {
        File dir = new File(path);
        if (!dir.isDirectory() && !dir.mkdirs())
            addInfo("创建文件夹失败：" + dir.getAbsolutePath());
    }

    public boolean zipFolder(String sourcePath, String toLocation) {
        final int BUFFER = 2048;

        File sourceFile = new File(sourcePath);
        try {
            BufferedInputStream origin = null;
            FileOutputStream dest = new FileOutputStream(toLocation);
            ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(
                    dest));
            if (sourceFile.isDirectory()) {
                zipSubFolder(out, sourceFile, sourceFile.getParent().length()+1);
            } else {
                byte data[] = new byte[BUFFER];
                FileInputStream fi = new FileInputStream(sourcePath);
                origin = new BufferedInputStream(fi, BUFFER);
                ZipEntry entry = new ZipEntry(getLastPathComponent(sourcePath));
                entry.setTime(sourceFile.lastModified()); // to keep modification time after unzipping
                out.putNextEntry(entry);
                int count;
                while ((count = origin.read(data, 0, BUFFER)) != -1) {
                    out.write(data, 0, count);
                }
            }
            out.close();
        } catch (Exception e) {
            addInfo(e.getMessage());
            return false;
        }
        return true;
    }

    private void zipSubFolder(ZipOutputStream out, File folder, int basePathLength) throws IOException {
        final int BUFFER = 2048;

        File[] fileList = folder.listFiles();
        BufferedInputStream origin = null;
        for (File file : fileList) {
            if (file.isDirectory()) {
                zipSubFolder(out, file, basePathLength);
            } else {
                byte data[] = new byte[BUFFER];
                String unmodifiedFilePath = file.getPath();
                String relativePath = unmodifiedFilePath
                        .substring(basePathLength);
                FileInputStream fi = new FileInputStream(unmodifiedFilePath);
                origin = new BufferedInputStream(fi, BUFFER);
                ZipEntry entry = new ZipEntry(relativePath);
                entry.setTime(file.lastModified()); // to keep modification time after unzipping
                out.putNextEntry(entry);
                int count;
                while ((count = origin.read(data, 0, BUFFER)) != -1) {
                    out.write(data, 0, count);
                }
                origin.close();
            }
        }
    }

    public String getLastPathComponent(String filePath) {
        String[] segments = filePath.split("/");
        if (segments.length == 0)
            return "";
        String lastPathComponent = segments[segments.length - 1];
        return lastPathComponent;
    }

    public boolean deleteDirectory(File directoryToBeDeleted) {
        File[] allContents = directoryToBeDeleted.listFiles();
        if (allContents != null) {
            for (File file : allContents) {
                deleteDirectory(file);
            }
        }
        return directoryToBeDeleted.delete();
    }
}