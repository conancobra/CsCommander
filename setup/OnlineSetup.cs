using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Threading.Tasks;
using System.Windows.Forms;

internal sealed class OnlineSetup : Form
{
    private const string ReleaseVersion = "__RELEASE_VERSION__";
    private const string PayloadUrl = "__PAYLOAD_URL__";
    private const string PayloadSha256 = "__PAYLOAD_SHA256__";
    private const string VlcUrl = "https://get.videolan.org/vlc/3.0.23/win64/vlc-3.0.23-win64.zip";
    private const string VlcSha256 = "992d19dbd0b8a7cde9167d2f7780b1ef6f92acc8a71acfa736101a21f35181e1";

    private readonly Label status;
    private readonly ProgressBar progress;
    private readonly Button installButton;
    private readonly CheckBox installMediaSupport;
    private bool installing;

    private OnlineSetup()
    {
        Text = "CsCommander Setup";
        ClientSize = new Size(560, 220);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;

        var heading = new Label();
        heading.Text = "Install CsCommander " + ReleaseVersion;
        heading.Font = new Font(Font.FontFamily, 14, FontStyle.Bold);
        heading.SetBounds(22, 18, 510, 28);
        Controls.Add(heading);

        var description = new Label();
        description.Text = "The application is downloaded during setup. Internet access is required.";
        description.SetBounds(24, 55, 510, 30);
        Controls.Add(description);

        installMediaSupport = new CheckBox();
        installMediaSupport.Text = "Add embedded AVI / MPG / WMV playback (downloads VLC media support)";
        installMediaSupport.Checked = true;
        installMediaSupport.SetBounds(24, 91, 510, 24);
        Controls.Add(installMediaSupport);

        status = new Label();
        status.Text = "VLC media support is optional and can be skipped to save the extra download.";
        status.SetBounds(24, 124, 510, 34);
        Controls.Add(status);

        progress = new ProgressBar();
        progress.Minimum = 0;
        progress.Maximum = 100;
        progress.SetBounds(24, 164, 510, 18);
        Controls.Add(progress);

        installButton = new Button();
        installButton.Text = "Install";
        installButton.SetBounds(434, 187, 100, 26);
        installButton.Click += InstallClicked;
        Controls.Add(installButton);

        AcceptButton = installButton;
    }

    private async void InstallClicked(object sender, EventArgs e)
    {
        if (installing) return;
        installing = true;
        installButton.Enabled = false;
        installMediaSupport.Enabled = false;
        string workDirectory = Path.Combine(Path.GetTempPath(), "CsCommander-Setup-" + Guid.NewGuid().ToString("N"));
        string appArchive = Path.Combine(workDirectory, "CsCommander-Windows-x64.zip");
        string vlcArchive = Path.Combine(workDirectory, "vlc-win64.zip");
        string extractedApp = Path.Combine(workDirectory, "app");
        string extractedVlc = Path.Combine(workDirectory, "vlc");
        string installDirectory = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "Programs", "CsCommander", "Current");
        bool includeMediaSupport = installMediaSupport.Checked;

        try
        {
            Directory.CreateDirectory(workDirectory);
            await Download(PayloadUrl, appArchive, "Downloading CsCommander...", 0, includeMediaSupport ? 65 : 100);
            if (!String.Equals(ComputeSha256(appArchive), PayloadSha256, StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("The CsCommander package failed its SHA-256 integrity check.");

            if (includeMediaSupport)
            {
                await Download(VlcUrl, vlcArchive, "Downloading VLC media support...", 65, 35);
                if (!String.Equals(ComputeSha256(vlcArchive), VlcSha256, StringComparison.OrdinalIgnoreCase))
                    throw new InvalidDataException("The VideoLAN package failed its SHA-256 integrity check.");
            }

            status.Text = "Installing CsCommander...";
            Directory.CreateDirectory(extractedApp);
            ZipFile.ExtractToDirectory(appArchive, extractedApp);
            string launcher = Path.Combine(extractedApp, "CsCommander.exe");
            string appDirectory = Path.Combine(extractedApp, "app");
            if (!File.Exists(launcher) || !Directory.Exists(appDirectory))
                throw new InvalidDataException("The downloaded package is missing application files.");

            if (includeMediaSupport)
            {
                status.Text = "Installing optional media support...";
                Directory.CreateDirectory(extractedVlc);
                ZipFile.ExtractToDirectory(vlcArchive, extractedVlc);
                string vlcRoot = FindVlcRoot(extractedVlc);
                if (vlcRoot == null)
                    throw new InvalidDataException("The VideoLAN package is missing libvlc.dll or its plugins.");
                Directory.Move(vlcRoot, Path.Combine(appDirectory, "vlc"));
            }

            if (Directory.Exists(installDirectory)) Directory.Delete(installDirectory, true);
            Directory.CreateDirectory(Path.GetDirectoryName(installDirectory));
            Directory.Move(extractedApp, installDirectory);
            CreateStartMenuShortcut(Path.Combine(installDirectory, "CsCommander.exe"));

            status.Text = "CsCommander is installed.";
            progress.Value = 100;
            string mediaText = includeMediaSupport ? " AVI/MPG video playback is ready." : " Media support was skipped.";
            DialogResult answer = MessageBox.Show(this, "CsCommander " + ReleaseVersion + " was installed." + mediaText + "\r\nStart it now?",
                "Installation complete", MessageBoxButtons.YesNo, MessageBoxIcon.Information);
            if (answer == DialogResult.Yes)
                Process.Start(new ProcessStartInfo(Path.Combine(installDirectory, "CsCommander.exe")) { UseShellExecute = true });
            Close();
        }
        catch (Exception ex)
        {
            status.Text = "Installation could not be completed.";
            installButton.Enabled = true;
            installMediaSupport.Enabled = true;
            installing = false;
            MessageBox.Show(this,
                "CsCommander could not be installed. Check your internet connection and try again.\r\n\r\n" + ex.Message,
                "Installation failed", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
        finally
        {
            try { if (Directory.Exists(workDirectory)) Directory.Delete(workDirectory, true); }
            catch { }
        }
    }

    private async Task Download(string url, string destination, string label, int start, int span)
    {
        status.Text = label;
        using (WebClient client = new TimeoutWebClient())
        {
            client.DownloadProgressChanged += delegate(object sender, DownloadProgressChangedEventArgs args)
            {
                progress.Value = Math.Max(0, Math.Min(100, start + args.ProgressPercentage * span / 100));
                status.Text = label + " " + args.ProgressPercentage + "%";
            };
            await client.DownloadFileTaskAsync(new Uri(url), destination);
        }
    }

    private static string FindVlcRoot(string directory)
    {
        string[] candidates = Directory.GetDirectories(directory, "*", SearchOption.AllDirectories);
        foreach (string candidate in candidates)
            if (File.Exists(Path.Combine(candidate, "libvlc.dll"))
                    && Directory.Exists(Path.Combine(candidate, "plugins"))) return candidate;
        return null;
    }

    private static void CreateStartMenuShortcut(string launcher)
    {
        string shortcutPath = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "CsCommander.lnk");
        Type shellType = Type.GetTypeFromProgID("WScript.Shell");
        if (shellType == null) throw new InvalidOperationException("Windows Script Host is unavailable.");
        object shell = Activator.CreateInstance(shellType);
        object shortcut = null;
        try
        {
            shortcut = shellType.InvokeMember("CreateShortcut", System.Reflection.BindingFlags.InvokeMethod,
                null, shell, new object[] { shortcutPath });
            Type shortcutType = shortcut.GetType();
            shortcutType.InvokeMember("TargetPath", System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { launcher });
            shortcutType.InvokeMember("WorkingDirectory", System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { Path.GetDirectoryName(launcher) });
            shortcutType.InvokeMember("Description", System.Reflection.BindingFlags.SetProperty, null, shortcut, new object[] { "CsCommander file manager" });
            shortcutType.InvokeMember("Save", System.Reflection.BindingFlags.InvokeMethod, null, shortcut, null);
        }
        finally
        {
            if (shortcut != null && Marshal.IsComObject(shortcut)) Marshal.ReleaseComObject(shortcut);
            if (Marshal.IsComObject(shell)) Marshal.ReleaseComObject(shell);
        }
    }

    private static string ComputeSha256(string path)
    {
        using (SHA256 algorithm = SHA256.Create())
        using (FileStream stream = File.OpenRead(path))
            return BitConverter.ToString(algorithm.ComputeHash(stream)).Replace("-", "").ToLowerInvariant();
    }

    private sealed class TimeoutWebClient : WebClient
    {
        protected override WebRequest GetWebRequest(Uri address)
        {
            WebRequest request = base.GetWebRequest(address);
            request.Timeout = 600000;
            HttpWebRequest httpRequest = request as HttpWebRequest;
            if (httpRequest != null) httpRequest.ReadWriteTimeout = 600000;
            return request;
        }
    }

    [STAThread]
    private static void Main()
    {
        ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new OnlineSetup());
    }
}
