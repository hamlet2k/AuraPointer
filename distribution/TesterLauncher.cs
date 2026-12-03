using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Text.RegularExpressions;
using System.Threading;

internal static class TesterLauncher
{
    private static readonly string Kit = AppDomain.CurrentDomain.BaseDirectory;
    private const string RemoteScript = "/data/local/tmp/aura-puck-pointer.sh";
    private const string Runner = "dev.aurapointer.prototype.test/dev.aurapointer.MotionTestRunner";
    private static string adb;

    private static int Main(string[] args)
    {
        bool interactive = args.Length == 0;
        try
        {
            adb = FindAdb();
            if (!interactive)
            {
                if (args.Length != 1 || args[0] != "--status")
                    throw new Exception("Supported command-line option is --status.");
                ReportStatus(ChoosePuck());
                return 0;
            }
            while (true)
            {
                Console.WriteLine("\nAura Pointer for XREAL Aura\n");
                Console.WriteLine("1  Pair a new puck\n2  Connect a paired puck\n3  Install or update\n4  Start a five-minute session\n5  Check status\n0  Exit");
                Console.Write("Choose an action > ");
                string choice = Console.ReadLine();
                if (choice == null || choice == "0") return 0;
                try
                {
                    switch (choice.Trim())
                    {
                        case "1": PairOrConnect(true); break;
                        case "2": PairOrConnect(false); break;
                        case "3": Install(ChoosePuck()); break;
                        case "4": StartSession(ChoosePuck()); break;
                        case "5": ReportStatus(ChoosePuck()); break;
                    }
                }
                catch (Exception ex) { Console.WriteLine(ex.Message); }
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine(ex.Message);
            if (interactive) { Console.WriteLine("Press Enter to close."); Console.ReadLine(); }
            return 1;
        }
    }

    private static string FindAdb()
    {
        var folders = new List<string> { Path.Combine(Kit, "platform-tools") };
        foreach (string sdk in new[] { Environment.GetEnvironmentVariable("ANDROID_HOME"),
                 Environment.GetEnvironmentVariable("ANDROID_SDK_ROOT"),
                 Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Android", "Sdk") })
            if (!String.IsNullOrWhiteSpace(sdk)) folders.Add(Path.Combine(sdk, "platform-tools"));
        folders.AddRange((Environment.GetEnvironmentVariable("PATH") ?? "").Split(';'));
        foreach (string folder in folders)
        {
            if (String.IsNullOrWhiteSpace(folder)) continue;
            string candidate = Path.Combine(folder.Trim().Trim('"'), "adb.exe");
            if (File.Exists(candidate)) return Path.GetFullPath(candidate);
        }
        throw new Exception("Extract Google's Windows Platform Tools into the platform-tools folder beside this launcher. See START-HERE.txt.");
    }

    private static string Adb(bool capture, params string[] args)
    {
        // Every argument is a known command, a validated endpoint/serial, or a fixed relative filename.
        string command = String.Join(" ", args.Select(arg => "\"" + arg + "\""));
        var info = new ProcessStartInfo(adb, command) {
            UseShellExecute = false, WorkingDirectory = Kit, RedirectStandardOutput = capture
        };
        using (Process process = Process.Start(info))
        {
            string output = capture ? process.StandardOutput.ReadToEnd().Trim() : "";
            process.WaitForExit();
            if (process.ExitCode != 0) throw new Exception("ADB failed. " + output);
            return output;
        }
    }

    private static void PairOrConnect(bool pair)
    {
        Console.WriteLine(pair ? "On the puck, open Wireless debugging > Pair device with pairing code."
                               : "Open the main Wireless debugging page on the puck.");
        Console.Write("Enter the IP address and port shown together (IPv4:port) > ");
        string endpoint = (Console.ReadLine() ?? "").Trim();
        string[] parts = endpoint.Split(':');
        IPAddress ip;
        int port;
        if (parts.Length != 2 || !IPAddress.TryParse(parts[0], out ip) || ip.AddressFamily != AddressFamily.InterNetwork
            || !Int32.TryParse(parts[1], out port) || port < 1 || port > 65535)
            throw new Exception("Enter the address and port, for example 192.168.1.20:37123.");
        Adb(false, pair ? "pair" : "connect", ip + ":" + port);
    }

    private static string ChoosePuck()
    {
        var serials = new List<string>();
        foreach (string line in Adb(true, "devices", "-l").Split('\n'))
        {
            Match match = Regex.Match(line.Trim(), @"^([A-Za-z0-9._:\-]+)\s+device\s+.*\bdevice:axrpuck\b");
            if (match.Success) serials.Add(match.Groups[1].Value);
        }
        if (serials.Count == 0)
            throw new Exception("No connected Aura puck found. Use Pair for first setup or Connect for an already paired puck.");
        if (serials.Count == 1) return serials[0];
        for (int i = 0; i < serials.Count; i++) Console.WriteLine((i + 1) + "  " + serials[i]);
        Console.Write("Choose the Aura puck to use > ");
        int index;
        if (!Int32.TryParse(Console.ReadLine(), out index) || index < 1 || index > serials.Count)
            throw new Exception("No puck selected.");
        return serials[index - 1];
    }

    private static void Install(string serial)
    {
        foreach (string file in new[] { "AuraPointer.apk", "AuraPointer-MotionTest.apk", "puck_pointer.sh" })
            if (!File.Exists(Path.Combine(Kit, file))) throw new Exception("Extract the entire ZIP before installing.");
        Adb(false, "-s", serial, "install", "-r", "AuraPointer.apk");
        Adb(false, "-s", serial, "install", "-r", "AuraPointer-MotionTest.apk");
        Adb(false, "-s", serial, "push", "puck_pointer.sh", RemoteScript);
        Console.WriteLine("Installed. Choose Start a five-minute session.");
    }

    private static string Shell(string serial, string command)
    {
        return Adb(true, "-s", serial, "shell", command);
    }

    private static bool HasMouse(string serial)
    {
        return Shell(serial, "dumpsys input | grep -E 'Device [0-9]+: Aura Puck Motion Mouse$' || true").Length > 0;
    }

    private static bool Installed(string serial)
    {
        return Shell(serial, "pm list instrumentation").Contains(Runner)
            && Shell(serial, "if test -r " + RemoteScript + "; then echo installed; fi") == "installed";
    }

    private static void ReportStatus(string serial)
    {
        Console.WriteLine("Aura connected. Tester kit " + (Installed(serial) ? "installed." : "needs installation."));
        Console.WriteLine("System mouse " + (HasMouse(serial) ? "active." : "inactive."));
    }

    private static void StartSession(string serial)
    {
        if (!Installed(serial)) throw new Exception("Choose Install or update first.");
        if (HasMouse(serial)) { Console.WriteLine("A pointer session is already active."); return; }
        const string log = "/data/local/tmp/aura-pointer-kit-session.log";
        Shell(serial, "nohup sh " + RemoteScript + " 300 </dev/null >" + log + " 2>&1 &");
        for (int attempt = 0; attempt < 15; attempt++)
        {
            string latest = Shell(serial, "tail -4 " + log);
            if (Regex.IsMatch(latest, @"samples=[1-9]\d*"))
            {
                Console.WriteLine("Pointer active for five minutes. Open Aura Pointer on the puck to adjust it. You may close this launcher.");
                return;
            }
            Thread.Sleep(300);
        }
        throw new Exception("The motion session did not start. " + Shell(serial, "tail -4 " + log));
    }
}
