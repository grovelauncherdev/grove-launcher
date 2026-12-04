using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;

namespace GroveSetup
{
    internal static class Program
    {
        [STAThread]
        private static void Main(string[] args)
        {
            ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
            Log.Init();

            bool silent = Has(args, "/S") || Has(args, "--silent");
            bool uninstallRun = Has(args, "/uninstall-run");
            bool uninstall = Has(args, "/uninstall");
            string dir = Arg(args, "/dir=") ?? Arg(args, "--dir=");
            if (dir == null)
            {
                dir = uninstall && !uninstallRun
                    ? Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location)
                    : Installer.DefaultDir;
            }

            try
            {
                if (uninstallRun)
                {
                    Uninstaller.Run(dir, silent);
                    return;
                }
                if (uninstall)
                {
                    Uninstaller.Start(dir, silent);
                    return;
                }
                if (silent)
                {
                    InstallerOptions.DesktopShortcut = Has(args, "/desktop") && !Has(args, "/nodesktop");
                    Installer.Install(dir, null, CancellationToken.None, true);
                    Log.Write("Silent install finished");
                    return;
                }

                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.Run(new SetupForm(dir));
            }
            catch (Exception ex)
            {
                Log.Error(ex);
                if (!silent)
                {
                    MessageBox.Show("Не удалось установить Grove.\n\n" + ex.Message,
                        "Grove", MessageBoxButtons.OK, MessageBoxIcon.Error);
                }
                Environment.ExitCode = 1;
            }
        }

        internal static bool Has(string[] args, string flag)
        {
            foreach (string arg in args)
            {
                if (string.Equals(arg, flag, StringComparison.OrdinalIgnoreCase))
                {
                    return true;
                }
            }
            return false;
        }

        internal static string Arg(string[] args, string prefix)
        {
            foreach (string arg in args)
            {
                if (arg.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                {
                    return arg.Substring(prefix.Length).Trim('"');
                }
            }
            return null;
        }
    }

    internal static class Log
    {
        private static readonly object Gate = new object();
        private static string path;

        public static void Init()
        {
            try
            {
                path = Path.Combine(Path.GetTempPath(), "GroveSetup.log");
                Write("Grove Setup " + BuildInfo.Version + " started");
            }
            catch
            {
            }
        }

        public static void Write(string message)
        {
            if (path == null)
            {
                return;
            }
            try
            {
                lock (Gate)
                {
                    File.AppendAllText(path,
                        DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "  " + message + Environment.NewLine,
                        Encoding.UTF8);
                }
            }
            catch
            {
            }
        }

        public static void Error(Exception ex)
        {
            Write("ERROR " + ex);
        }
    }

    internal sealed class ProgressInfo
    {
        public readonly long Done;
        public readonly long Total;
        public readonly string Status;

        public ProgressInfo(long done, long total, string status)
        {
            Done = done;
            Total = total;
            Status = status;
        }

        public double Fraction
        {
            get { return Total > 0 ? Math.Min(1.0, (double)Done / Total) : 0.0; }
        }
    }

    internal static class InstallerOptions
    {
        public static bool DesktopShortcut = true;
    }

    internal static class EmbeddedPayload
    {
        private const int FooterSize = 48;
        private const string Magic = "GRVPAY01";

        public static bool TryRead(out long offset, out long length, out string hash)
        {
            offset = 0;
            length = 0;
            hash = null;

            string self = Assembly.GetExecutingAssembly().Location;
            using (FileStream stream = File.OpenRead(self))
            {
                if (stream.Length < FooterSize)
                {
                    return false;
                }

                stream.Seek(-FooterSize, SeekOrigin.End);
                byte[] footer = new byte[FooterSize];
                ReadExactly(stream, footer, 0, FooterSize);

                string magic = Encoding.ASCII.GetString(footer, 40, 8);
                if (!string.Equals(magic, Magic, StringComparison.Ordinal))
                {
                    return false;
                }

                length = BitConverter.ToInt64(footer, 0);
                if (length <= 0 || length > stream.Length - FooterSize)
                {
                    return false;
                }

                offset = stream.Length - FooterSize - length;

                StringBuilder builder = new StringBuilder(64);
                for (int index = 8; index < 40; index++)
                {
                    builder.Append(footer[index].ToString("x2"));
                }
                hash = builder.ToString();
                return true;
            }
        }

        public static void CopyTo(string destination, long offset, long length,
            IProgress<ProgressInfo> progress, CancellationToken token)
        {
            string self = Assembly.GetExecutingAssembly().Location;
            using (FileStream input = File.OpenRead(self))
            using (FileStream output = new FileStream(destination, FileMode.Create, FileAccess.Write,
                FileShare.None, 81920, true))
            {
                input.Seek(offset, SeekOrigin.Begin);
                byte[] buffer = new byte[81920];
                long done = 0;

                while (done < length)
                {
                    token.ThrowIfCancellationRequested();
                    int want = (int)Math.Min(buffer.Length, length - done);
                    int read = input.Read(buffer, 0, want);
                    if (read <= 0)
                    {
                        throw new EndOfStreamException("Встроенный архив повреждён.");
                    }
                    output.Write(buffer, 0, read);
                    done += read;
                    if (progress != null)
                    {
                        progress.Report(new ProgressInfo(done, length, "Подготовка Grove..."));
                    }
                }
            }
        }

        private static void ReadExactly(Stream stream, byte[] buffer, int offset, int count)
        {
            int done = 0;
            while (done < count)
            {
                int read = stream.Read(buffer, offset + done, count - done);
                if (read <= 0)
                {
                    throw new EndOfStreamException();
                }
                done += read;
            }
        }
    }

    internal static class Installer
    {
        private static readonly string[] AppEntries =
        {
            "Grove.exe",
            "Uninstall.exe",
            "app",
            "runtime"
        };

        public static string DefaultDir
        {
            get
            {
                return Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "Programs",
                    "Grove");
            }
        }

        public static bool IsInstalled(string dir)
        {
            return File.Exists(Path.Combine(dir, "Grove.exe"));
        }

        public static bool IsRunning(string dir)
        {
            string prefix = dir.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                + Path.DirectorySeparatorChar;
            foreach (Process process in Process.GetProcessesByName("Grove"))
            {
                try
                {
                    string file = process.MainModule.FileName;
                    if (file.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                    {
                        return true;
                    }
                }
                catch
                {
                }
            }
            return false;
        }

        public static void KillRunning(string dir)
        {
            string prefix = dir.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                + Path.DirectorySeparatorChar;
            foreach (Process process in Process.GetProcessesByName("Grove"))
            {
                try
                {
                    string file = process.MainModule.FileName;
                    if (!file.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                    {
                        continue;
                    }
                    process.Kill();
                    process.WaitForExit(5000);
                    Log.Write("Closed running Grove: " + file);
                }
                catch (Exception ex)
                {
                    Log.Write("Could not close Grove: " + ex.Message);
                }
            }
        }

        public static void Install(string dir, IProgress<ProgressInfo> progress, CancellationToken token, bool silent)
        {
            dir = Path.GetFullPath(dir);
            ValidateDir(dir);

            KillRunning(dir);

            string temp = Path.Combine(Path.GetTempPath(), "grove-setup-" + Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(temp);
            string zip = Path.Combine(temp, "Grove-win-x64.zip");

            long embeddedOffset;
            long embeddedLength;
            string embeddedHash;
            bool embedded = EmbeddedPayload.TryRead(out embeddedOffset, out embeddedLength, out embeddedHash);

            try
            {
                if (embedded)
                {
                    Report(progress, 0, embeddedLength, "Подготовка Grove...");
                    EmbeddedPayload.CopyTo(zip, embeddedOffset, embeddedLength, progress, token);
                }
                else
                {
                    Report(progress, 0, BuildInfo.PayloadSize, "Скачивание Grove...");
                    Download(zip, progress, token);
                }
                token.ThrowIfCancellationRequested();

                Report(progress, 1, 1, "Проверка файлов...");
                string expected = embedded ? embeddedHash : BuildInfo.PayloadSha256;
                string hash = Sha256(zip);
                if (!embedded && !string.Equals(hash, expected, StringComparison.OrdinalIgnoreCase))
                {
                    Log.Write("Payload hash mismatch, downloading again");
                    File.Delete(zip);
                    Report(progress, 0, BuildInfo.PayloadSize, "Файл повреждён. Скачиваем заново...");
                    Download(zip, progress, token);
                    hash = Sha256(zip);
                }
                if (!string.Equals(hash, expected, StringComparison.OrdinalIgnoreCase))
                {
                    throw new InvalidDataException(
                        "Файл приложения повреждён: контрольная сумма не совпала. Попробуйте ещё раз.");
                }

                token.ThrowIfCancellationRequested();
                Report(progress, 1, 1, "Распаковка...");
                PrepareDir(dir);
                ZipFile.ExtractToDirectory(zip, dir);

                Report(progress, 1, 1, "Создание ярлыков...");
                Shortcuts.Create(dir, InstallerOptions.DesktopShortcut);
                RegistryEntry.Write(dir);

                string self = Assembly.GetExecutingAssembly().Location;
                string uninstaller = Path.Combine(dir, "Uninstall.exe");
                if (!string.Equals(self, uninstaller, StringComparison.OrdinalIgnoreCase))
                {
                    if (embedded)
                    {
                        CopySelfWithoutPayload(uninstaller, embeddedOffset);
                    }
                    else
                    {
                        File.Copy(self, uninstaller, true);
                    }
                }

                Report(progress, 1, 1, "Готово");
                Log.Write("Installed to " + dir);
            }
            finally
            {
                try
                {
                    Directory.Delete(temp, true);
                }
                catch
                {
                }
            }
        }

        private static void Report(IProgress<ProgressInfo> progress, long done, long total, string status)
        {
            if (progress != null)
            {
                progress.Report(new ProgressInfo(done, total, status));
            }
        }

        private const int DownloadAttempts = 8;
        private static readonly TimeSpan ConnectTimeout = TimeSpan.FromSeconds(60);
        private static readonly TimeSpan StallTimeout = TimeSpan.FromSeconds(60);

        private static void Download(string destination, IProgress<ProgressInfo> progress, CancellationToken token)
        {
            long expected = BuildInfo.PayloadSize;
            Exception last = null;

            for (int attempt = 1; attempt <= DownloadAttempts; attempt++)
            {
                token.ThrowIfCancellationRequested();

                long have = File.Exists(destination) ? new FileInfo(destination).Length : 0;
                if (have > expected)
                {
                    TryDelete(destination);
                    have = 0;
                }
                if (have == expected)
                {
                    Log.Write("Download already complete: " + have + " bytes");
                    Report(progress, have, expected, "Скачивание Grove...");
                    return;
                }

                if (attempt > 1)
                {
                    int delay = Math.Min(15, 1 << (attempt - 2));
                    int percent = expected > 0 ? (int)(have * 100 / expected) : 0;
                    Log.Write("Download retry " + attempt + "/" + DownloadAttempts + " after " + delay +
                        "s at " + have + " bytes (" + percent + "%)");
                    Report(progress, have, expected, "Скачивание прервалось на " + percent +
                        "%. Повторная попытка " + attempt + " из " + DownloadAttempts + "...");
                    if (token.WaitHandle.WaitOne(TimeSpan.FromSeconds(delay)))
                    {
                        token.ThrowIfCancellationRequested();
                    }
                }

                try
                {
                    DownloadAttempt(destination, have, expected, progress, token);
                    long size = new FileInfo(destination).Length;
                    if (size != expected)
                    {
                        throw new IOException("Загружено " + size + " из " + expected + " байт.");
                    }
                    Log.Write("Downloaded " + size + " bytes in attempt " + attempt);
                    return;
                }
                catch (OperationCanceledException)
                {
                    if (token.IsCancellationRequested)
                    {
                        throw;
                    }
                    last = new TimeoutException("Сервер перестал присылать данные.");
                    Log.Write("Download attempt " + attempt + " timed out");
                }
                catch (IOException ex)
                {
                    last = ex;
                    Log.Write("Download attempt " + attempt + " failed: " + ex.Message);
                }
                catch (HttpRequestException ex)
                {
                    last = ex;
                    Log.Write("Download attempt " + attempt + " failed: " + ex.Message);
                }
                catch (WebException ex)
                {
                    last = ex;
                    Log.Write("Download attempt " + attempt + " failed: " + ex.Message);
                }
            }

            throw new IOException(
                "Не удалось скачать файл приложения за " + DownloadAttempts +
                " попыток. Проверьте подключение к интернету и запустите установку ещё раз. " +
                "Если соединение нестабильно, скачайте офлайн-установщик со страницы релиза." +
                (last == null ? string.Empty : "\n\nПоследняя ошибка: " + last.Message), last);
        }

        private static void DownloadAttempt(string destination, long have, long expected,
            IProgress<ProgressInfo> progress, CancellationToken token)
        {
            HttpWebRequest request = (HttpWebRequest)WebRequest.Create(BuildInfo.PayloadUrl);
            request.UserAgent = "GroveSetup/" + BuildInfo.Version;
            request.Timeout = (int)ConnectTimeout.TotalMilliseconds;
            request.ReadWriteTimeout = (int)StallTimeout.TotalMilliseconds;
            request.AllowAutoRedirect = true;
            request.KeepAlive = false;
            if (have > 0)
            {
                request.AddRange(have);
            }

            using (HttpWebResponse response = (HttpWebResponse)request.GetResponse())
            {
                if (response.StatusCode != HttpStatusCode.OK &&
                    response.StatusCode != HttpStatusCode.PartialContent)
                {
                    throw new IOException("Сервер вернул ошибку " + (int)response.StatusCode +
                        " " + response.StatusDescription + ".");
                }

                bool resumed = response.StatusCode == HttpStatusCode.PartialContent;
                if (resumed)
                {
                    string contentRange = response.Headers["Content-Range"];
                    ContentRangeHeaderValue range = null;
                    if (!string.IsNullOrEmpty(contentRange))
                    {
                        ContentRangeHeaderValue.TryParse(contentRange, out range);
                    }
                    if (range == null || !range.From.HasValue || range.From.Value != have)
                    {
                        TryDelete(destination);
                        throw new IOException("Сервер вернул неверный диапазон файла. Начинаем заново.");
                    }
                }

                long done = resumed ? have : 0;
                FileMode mode = resumed ? FileMode.Append : FileMode.Create;
                long contentLength = response.ContentLength;
                Log.Write("Response " + (int)response.StatusCode + " at " + have + " bytes, length " +
                    contentLength + (resumed ? ", resuming" : ", restarting"));
                if (contentLength > 0 && done + contentLength != expected)
                {
                    Log.Write("Content-Length " + contentLength + " at " + done +
                        " differs from expected " + expected);
                }

                Report(progress, done, expected, "Скачивание Grove...");

                using (Stream input = response.GetResponseStream())
                using (FileStream output = new FileStream(destination, mode, FileAccess.Write,
                    FileShare.None, 81920, true))
                {
                    byte[] buffer = new byte[81920];

                    while (done < expected)
                    {
                        token.ThrowIfCancellationRequested();
                        int want = (int)Math.Min(buffer.Length, expected - done);
                        int read = input.Read(buffer, 0, want);
                        if (read <= 0)
                        {
                            throw new IOException("Поток завершился на " + done +
                                " из " + expected + " байт.");
                        }

                        output.Write(buffer, 0, read);
                        done += read;
                        Report(progress, done, expected, "Скачивание Grove...");
                    }
                }
            }
        }

        private static void TryDelete(string path)
        {
            try
            {
                if (File.Exists(path))
                {
                    File.Delete(path);
                }
            }
            catch (Exception ex)
            {
                Log.Write("Could not delete " + path + ": " + ex.Message);
            }
        }

        private static string Sha256(string path)
        {
            using (SHA256 sha = SHA256.Create())
            using (FileStream stream = File.OpenRead(path))
            {
                return BitConverter.ToString(sha.ComputeHash(stream))
                    .Replace("-", string.Empty)
                    .ToLowerInvariant();
            }
        }

        private static void ValidateDir(string dir)
        {
            string full = dir.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar);
            if (full.Length <= 3)
            {
                throw new ArgumentException("Выберите папку для установки.");
            }

            string root = Path.GetPathRoot(full);
            if (root != null &&
                string.Equals(full, root.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar),
                    StringComparison.OrdinalIgnoreCase))
            {
                throw new ArgumentException("Нельзя устанавливать Grove в корень диска.");
            }

            string[] forbidden =
            {
                Environment.GetFolderPath(Environment.SpecialFolder.Windows),
                Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
                Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),
                Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments)
            };

            foreach (string item in forbidden)
            {
                if (string.IsNullOrEmpty(item))
                {
                    continue;
                }
                string trimmed = item.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar);
                if (string.Equals(full, trimmed, StringComparison.OrdinalIgnoreCase))
                {
                    throw new ArgumentException("Выберите отдельную папку, а не системную или личную.");
                }
            }
        }

        private static void PrepareDir(string dir)
        {
            if (Directory.Exists(dir))
            {
                bool looksLikeGrove =
                    File.Exists(Path.Combine(dir, "Grove.exe")) ||
                    Directory.Exists(Path.Combine(dir, "app"));

                if (!looksLikeGrove && Directory.GetFileSystemEntries(dir).Length > 0)
                {
                    throw new InvalidOperationException(
                        "Папка не пустая и не похожа на установку Grove. Выберите пустую папку.");
                }

                foreach (string name in AppEntries)
                {
                    string item = Path.Combine(dir, name);
                    if (Directory.Exists(item))
                    {
                        Directory.Delete(item, true);
                    }
                    else if (File.Exists(item))
                    {
                        File.Delete(item);
                    }
                }
            }

            Directory.CreateDirectory(dir);
        }

        private static void CopySelfWithoutPayload(string destination, long length)
        {
            string self = Assembly.GetExecutingAssembly().Location;
            using (FileStream input = File.OpenRead(self))
            using (FileStream output = new FileStream(destination, FileMode.Create, FileAccess.Write,
                FileShare.None))
            {
                byte[] buffer = new byte[81920];
                long remaining = length;
                while (remaining > 0)
                {
                    int read = input.Read(buffer, 0, (int)Math.Min(buffer.Length, remaining));
                    if (read <= 0)
                    {
                        throw new EndOfStreamException("Не удалось подготовить удалятор.");
                    }
                    output.Write(buffer, 0, read);
                    remaining -= read;
                }
            }
        }
    }

    internal static class Shortcuts
    {
        public static void Create(string dir, bool desktop)
        {
            string target = Path.Combine(dir, "Grove.exe");
            string startMenu = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.Programs), "Grove.lnk");
            CreateLink(startMenu, target, dir, "Grove — лаунчер Minecraft");

            if (desktop)
            {
                string desktopPath = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Grove.lnk");
                CreateLink(desktopPath, target, dir, "Grove — лаунчер Minecraft");
            }
        }

        public static void Remove()
        {
            TryDelete(Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.Programs), "Grove.lnk"));
            TryDelete(Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "Grove.lnk"));
        }

        private static void CreateLink(string path, string target, string work, string description)
        {
            try
            {
                Type shellType = Type.GetTypeFromProgID("WScript.Shell");
                dynamic shell = Activator.CreateInstance(shellType);
                dynamic link = shell.CreateShortcut(path);
                link.TargetPath = target;
                link.WorkingDirectory = work;
                link.IconLocation = target + ",0";
                link.Description = description;
                link.Save();
            }
            catch (Exception ex)
            {
                Log.Write("Shortcut failed: " + ex.Message);
            }
        }

        private static void TryDelete(string path)
        {
            try
            {
                if (File.Exists(path))
                {
                    File.Delete(path);
                }
            }
            catch (Exception ex)
            {
                Log.Write("Could not delete shortcut: " + ex.Message);
            }
        }
    }

    internal static class RegistryEntry
    {
        private const string KeyPath = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\Grove";

        public static void Write(string dir)
        {
            using (RegistryKey key = Registry.CurrentUser.CreateSubKey(KeyPath))
            {
                if (key == null)
                {
                    return;
                }
                string exe = Path.Combine(dir, "Grove.exe");
                string uninstall = Path.Combine(dir, "Uninstall.exe");
                key.SetValue("DisplayName", "Grove");
                key.SetValue("DisplayVersion", BuildInfo.Version);
                key.SetValue("Publisher", "Grove");
                key.SetValue("InstallLocation", dir);
                key.SetValue("DisplayIcon", exe);
                key.SetValue("UninstallString", "\"" + uninstall + "\" /uninstall /dir=\"" + dir + "\"");
                key.SetValue("QuietUninstallString",
                    "\"" + uninstall + "\" /uninstall /S /dir=\"" + dir + "\"");
                key.SetValue("NoModify", 1, RegistryValueKind.DWord);
                key.SetValue("NoRepair", 1, RegistryValueKind.DWord);
                key.SetValue("EstimatedSize",
                    (int)Math.Max(1, BuildInfo.PayloadSize / 1024), RegistryValueKind.DWord);
            }
        }

        public static void Remove()
        {
            try
            {
                Registry.CurrentUser.DeleteSubKeyTree(KeyPath, false);
            }
            catch (Exception ex)
            {
                Log.Write("Could not remove uninstall entry: " + ex.Message);
            }
        }
    }

    internal static class Uninstaller
    {
        public static void Start(string dir, bool silent)
        {
            if (!silent)
            {
                DialogResult answer = MessageBox.Show(
                    "Удалить Grove и ярлыки?\n\nНастройки, аккаунты и миры останутся.",
                    "Grove", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
                if (answer != DialogResult.Yes)
                {
                    return;
                }
            }

            string temp = Path.Combine(Path.GetTempPath(),
                "GroveUninstall-" + Guid.NewGuid().ToString("N") + ".exe");
            File.Copy(Assembly.GetExecutingAssembly().Location, temp, true);

            string arguments = "/uninstall-run /dir=\"" + dir + "\"" + (silent ? " /S" : string.Empty);
            ProcessStartInfo info = new ProcessStartInfo(temp, arguments);
            info.UseShellExecute = false;
            Process.Start(info);
            Log.Write("Uninstaller started from " + temp);
        }

        public static void Run(string dir, bool silent)
        {
            Thread.Sleep(700);
            try
            {
                Installer.KillRunning(dir);
                Shortcuts.Remove();
                RegistryEntry.Remove();

                if (Directory.Exists(dir))
                {
                    for (int attempt = 0; attempt < 6; attempt++)
                    {
                        try
                        {
                            Directory.Delete(dir, true);
                            break;
                        }
                        catch
                        {
                            if (attempt == 5)
                            {
                                throw;
                            }
                            Thread.Sleep(500);
                        }
                    }
                }

                if (!silent)
                {
                    MessageBox.Show("Grove удалён.", "Grove",
                        MessageBoxButtons.OK, MessageBoxIcon.Information);
                }
                Log.Write("Uninstalled " + dir);
            }
            catch (Exception ex)
            {
                Log.Error(ex);
                if (!silent)
                {
                    MessageBox.Show("Не удалось удалить Grove полностью:\n" + ex.Message,
                        "Grove", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                }
            }
            finally
            {
                SelfDelete();
            }
        }

        private static void SelfDelete()
        {
            try
            {
                string self = Assembly.GetExecutingAssembly().Location;
                ProcessStartInfo info = new ProcessStartInfo("cmd.exe",
                    "/c ping 127.0.0.1 -n 3 > nul & del /f /q \"" + self + "\"");
                info.UseShellExecute = false;
                info.CreateNoWindow = true;
                Process.Start(info);
            }
            catch
            {
            }
        }
    }

    internal sealed class SetupForm : Form
    {
        private static readonly Color Bg = Color.FromArgb(15, 20, 16);
        private static readonly Color PanelColor = Color.FromArgb(24, 31, 24);
        private static readonly Color Accent = Color.FromArgb(200, 232, 163);
        private static readonly Color TextColor = Color.FromArgb(232, 240, 228);
        private static readonly Color Muted = Color.FromArgb(150, 164, 146);

        private readonly Label title;
        private readonly Label subtitle;
        private readonly Label status;
        private readonly Label percent;
        private readonly Panel barBg;
        private readonly Panel barFill;
        private readonly TextBox pathBox;
        private readonly Button browse;
        private readonly Button action;
        private readonly Button secondary;
        private readonly CheckBox desktop;

        private CancellationTokenSource cts;
        private bool busy;
        private bool done;

        public SetupForm(string dir)
        {
            Text = "Grove — установка";
            ClientSize = new Size(560, 390);
            BackColor = Bg;
            ForeColor = TextColor;
            Font = new Font("Segoe UI", 9.5f);
            FormBorderStyle = FormBorderStyle.FixedSingle;
            MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            DoubleBuffered = true;

            try
            {
                Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            }
            catch
            {
            }

            Panel top = new Panel();
            top.BackColor = Accent;
            top.Dock = DockStyle.Top;
            top.Height = 4;
            Controls.Add(top);

            PictureBox logo = new PictureBox();
            logo.Location = new Point(28, 28);
            logo.Size = new Size(54, 54);
            logo.SizeMode = PictureBoxSizeMode.Zoom;
            logo.BackColor = Bg;
            try
            {
                logo.Image = Icon.ToBitmap();
            }
            catch
            {
            }
            Controls.Add(logo);

            title = new Label();
            title.Text = "Grove";
            title.Location = new Point(96, 24);
            title.AutoSize = true;
            title.Font = new Font("Segoe UI Semibold", 26f);
            title.ForeColor = TextColor;
            Controls.Add(title);

            subtitle = new Label();
            subtitle.Text = "Лаунчер Minecraft: Java Edition";
            subtitle.Location = new Point(100, 74);
            subtitle.AutoSize = true;
            subtitle.ForeColor = Muted;
            subtitle.Font = new Font("Segoe UI", 10f);
            Controls.Add(subtitle);

            Label folderLabel = new Label();
            folderLabel.Text = "Папка установки";
            folderLabel.Location = new Point(30, 126);
            folderLabel.AutoSize = true;
            folderLabel.ForeColor = Muted;
            Controls.Add(folderLabel);

            pathBox = new TextBox();
            pathBox.Location = new Point(30, 148);
            pathBox.Width = 400;
            pathBox.Text = dir;
            pathBox.ReadOnly = true;
            pathBox.BackColor = PanelColor;
            pathBox.ForeColor = TextColor;
            pathBox.BorderStyle = BorderStyle.FixedSingle;
            Controls.Add(pathBox);

            browse = MakeButton("Обзор", false);
            browse.Location = new Point(440, 146);
            browse.Width = 88;
            browse.Height = 28;
            browse.Click += OnBrowse;
            Controls.Add(browse);

            barBg = new Panel();
            barBg.Location = new Point(30, 202);
            barBg.Size = new Size(500, 6);
            barBg.BackColor = PanelColor;
            Controls.Add(barBg);

            barFill = new Panel();
            barFill.Location = new Point(0, 0);
            barFill.Size = new Size(0, 6);
            barFill.BackColor = Accent;
            barBg.Controls.Add(barFill);

            status = new Label();
            status.Text = "Готов к установке";
            status.Location = new Point(30, 216);
            status.AutoSize = true;
            status.ForeColor = Muted;
            Controls.Add(status);

            percent = new Label();
            percent.Text = string.Empty;
            percent.Location = new Point(470, 216);
            percent.Size = new Size(60, 20);
            percent.TextAlign = ContentAlignment.TopRight;
            percent.ForeColor = Muted;
            Controls.Add(percent);

            desktop = new CheckBox();
            desktop.Text = "Создать ярлык на рабочем столе";
            desktop.Location = new Point(30, 252);
            desktop.AutoSize = true;
            desktop.ForeColor = TextColor;
            desktop.Checked = true;
            Controls.Add(desktop);

            Label version = new Label();
            version.Text = "Версия " + BuildInfo.Version;
            version.Location = new Point(30, 356);
            version.AutoSize = true;
            version.ForeColor = Color.FromArgb(100, 112, 98);
            Controls.Add(version);

            action = MakeButton(Installer.IsInstalled(dir) ? "Обновить" : "Установить", true);
            action.Location = new Point(380, 318);
            action.Width = 150;
            action.Height = 40;
            action.Click += OnAction;
            Controls.Add(action);

            secondary = MakeButton("Отмена", false);
            secondary.Location = new Point(250, 318);
            secondary.Width = 120;
            secondary.Height = 40;
            secondary.Click += OnSecondary;
            Controls.Add(secondary);

            AcceptButton = action;
            CancelButton = secondary;
            pathBox.TabStop = false;
            Shown += delegate { action.Focus(); };
            FormClosing += OnFormClosing;
        }

        private void OnFormClosing(object sender, FormClosingEventArgs e)
        {
            if (busy)
            {
                e.Cancel = true;
                if (cts != null)
                {
                    cts.Cancel();
                }
                status.Text = "Отмена...";
            }
        }

        private static Button MakeButton(string text, bool primary)
        {
            Button button = new Button();
            button.Text = text;
            button.FlatStyle = FlatStyle.Flat;
            button.FlatAppearance.BorderSize = 0;
            button.FlatAppearance.MouseOverBackColor = primary
                ? Color.FromArgb(214, 240, 183)
                : Color.FromArgb(34, 43, 34);
            button.FlatAppearance.MouseDownBackColor = primary
                ? Color.FromArgb(178, 212, 143)
                : Color.FromArgb(20, 26, 20);
            button.BackColor = primary ? Accent : PanelColor;
            button.ForeColor = primary ? Bg : TextColor;
            button.Font = new Font("Segoe UI Semibold", 9.5f);
            button.Cursor = Cursors.Hand;
            button.UseVisualStyleBackColor = false;
            return button;
        }

        private void OnBrowse(object sender, EventArgs e)
        {
            if (busy)
            {
                return;
            }
            using (FolderBrowserDialog dialog = new FolderBrowserDialog())
            {
                dialog.Description = "Выберите папку для установки Grove";
                dialog.SelectedPath = pathBox.Text;
                dialog.ShowNewFolderButton = true;
                if (dialog.ShowDialog(this) == DialogResult.OK)
                {
                    pathBox.Text = dialog.SelectedPath;
                }
            }
        }

        private async void OnAction(object sender, EventArgs e)
        {
            if (done)
            {
                Launch();
                return;
            }
            if (busy)
            {
                return;
            }

            string target = pathBox.Text.Trim();
            try
            {
                if (Installer.IsRunning(target))
                {
                    DialogResult answer = MessageBox.Show(this,
                        "Grove сейчас запущен. Закрыть его, чтобы продолжить?",
                        "Grove", MessageBoxButtons.YesNo, MessageBoxIcon.Question);
                    if (answer != DialogResult.Yes)
                    {
                        return;
                    }
                    Installer.KillRunning(target);
                }
            }
            catch (Exception ex)
            {
                Log.Write("Could not check running Grove: " + ex.Message);
            }

            busy = true;
            done = false;
            cts = new CancellationTokenSource();
            SetBusy(true);
            status.Text = "Подготовка...";
            percent.Text = string.Empty;
            barFill.Width = 0;

            try
            {
                InstallerOptions.DesktopShortcut = desktop.Checked;
                Progress<ProgressInfo> progress = new Progress<ProgressInfo>(UpdateProgress);
                await Task.Run(() => Installer.Install(target, progress, cts.Token, false));
                done = true;
                ShowDone(target);
            }
            catch (OperationCanceledException)
            {
                status.Text = "Установка отменена";
                percent.Text = string.Empty;
                barFill.Width = 0;
                SetBusy(false);
            }
            catch (Exception ex)
            {
                Log.Error(ex);
                status.Text = "Ошибка установки";
                MessageBox.Show(this, ex.Message, "Grove",
                    MessageBoxButtons.OK, MessageBoxIcon.Error);
                SetBusy(false);
            }
            finally
            {
                busy = false;
                if (cts != null)
                {
                    cts.Dispose();
                    cts = null;
                }
            }
        }

        private void OnSecondary(object sender, EventArgs e)
        {
            if (busy && cts != null)
            {
                cts.Cancel();
                secondary.Enabled = false;
                status.Text = "Отмена...";
                return;
            }
            Close();
        }

        private void SetBusy(bool value)
        {
            browse.Enabled = !value;
            desktop.Enabled = !value;
            action.Enabled = !value;
            secondary.Enabled = true;
            secondary.Text = value ? "Отмена" : "Закрыть";
            pathBox.Enabled = !value;
        }

        private void ShowDone(string target)
        {
            title.Text = "Готово";
            subtitle.Text = "Grove установлен";
            status.Text = "Установка завершена";
            percent.Text = string.Empty;
            barFill.Width = barBg.Width;
            action.Text = "Запустить Grove";
            action.Enabled = true;
            secondary.Text = "Закрыть";
            secondary.Enabled = true;
            browse.Enabled = false;
            desktop.Enabled = false;
            pathBox.Text = target;
            pathBox.Enabled = true;
            action.Focus();
        }

        private void UpdateProgress(ProgressInfo info)
        {
            status.Text = info.Status;
            if (info.Total > 0)
            {
                double fraction = info.Fraction;
                barFill.Width = (int)Math.Round(barBg.Width * fraction);
                percent.Text = ((int)Math.Round(fraction * 100)) + "%";
            }
            else
            {
                barFill.Width = 0;
                percent.Text = string.Empty;
            }
        }

        private void Launch()
        {
            try
            {
                string exe = Path.Combine(pathBox.Text.Trim(), "Grove.exe");
                if (File.Exists(exe))
                {
                    ProcessStartInfo info = new ProcessStartInfo(exe);
                    info.WorkingDirectory = Path.GetDirectoryName(exe);
                    info.UseShellExecute = true;
                    Process.Start(info);
                }
            }
            catch (Exception ex)
            {
                Log.Error(ex);
            }
            Close();
        }
    }
}
