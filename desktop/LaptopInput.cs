using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Text;
using System.Web.Script.Serialization;

internal static class LaptopInput
{
    [DllImport("user32.dll")] private static extern bool SetCursorPos(int x, int y);
    [DllImport("user32.dll")] private static extern bool SetProcessDpiAwarenessContext(IntPtr context);
    [DllImport("user32.dll")] private static extern int GetSystemMetrics(int index);
    [DllImport("user32.dll")] private static extern void mouse_event(uint flags, int x, int y, int data, UIntPtr info);
    [DllImport("user32.dll")] private static extern uint SendInput(uint count, Input[] inputs, int size);

    [StructLayout(LayoutKind.Sequential)]
    private struct Input
    {
        public uint Type;
        public InputUnion Data;
    }
    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public KeyboardInput Keyboard;
        [FieldOffset(0)] public MouseInput Mouse;
    }
    [StructLayout(LayoutKind.Sequential)]
    private struct KeyboardInput
    {
        public ushort Key, Scan;
        public uint Flags, Time;
        public UIntPtr Info;
    }
    [StructLayout(LayoutKind.Sequential)]
    private struct MouseInput
    {
        public int X, Y;
        public uint Data, Flags, Time;
        public UIntPtr Info;
    }
    private sealed class Command
    {
        public Command() { }
        public string kind { get; set; }
        public int x { get; set; }
        public int y { get; set; }
        public bool down { get; set; }
        public string text { get; set; }
        public string key { get; set; }
        public Command destination { get; set; }
    }
    private static readonly Dictionary<string, ushort> Keys = new Dictionary<string, ushort>
    {
        { "Enter", 13 }, { "Escape", 27 }, { "Backspace", 8 }, { "Tab", 9 },
        { "Up", 38 }, { "Down", 40 }, { "Left", 37 }, { "Right", 39 }
    };
    private static void Key(ushort key, ushort scan, uint flags)
    {
        var down = new Input { Type = 1 };
        down.Data.Keyboard = new KeyboardInput { Key = key, Scan = scan, Flags = flags };
        var up = down;
        up.Data.Keyboard.Flags |= 2;
        SendInput(2, new[] { down, up }, Marshal.SizeOf(typeof(Input)));
    }
    private static void Mouse(uint flags, int data = 0)
    {
        mouse_event(flags, 0, 0, data, UIntPtr.Zero);
    }
    private static void Click(uint down, uint up)
    {
        var press = new Input();
        var release = new Input();
        press.Data.Mouse.Flags = down;
        release.Data.Mouse.Flags = up;
        SendInput(2, new[] { press, release }, Marshal.SizeOf(typeof(Input)));
    }
    private static void Apply(Command command)
    {
        ushort key;
        switch (command.kind)
        {
            case "key":
                if (command.key != null && Keys.TryGetValue(command.key, out key)) Key(key, 0, 0);
                return;
            case "text":
                if (command.text != null && command.text.Length <= 400)
                    foreach (char character in command.text) Key(0, character, 4);
                return;
        }
        if (command.kind != "click" && command.kind != "double" && command.kind != "right"
            && command.kind != "scroll" && command.kind != "drag") return;
        SetCursorPos(command.x, command.y);
        switch (command.kind)
        {
            case "click": Click(2, 4); break;
            case "double": Click(2, 4); Click(2, 4); break;
            case "right": Click(8, 16); break;
            case "scroll": Mouse(2048, command.down ? -120 : 120); break;
            case "drag":
                if (command.destination == null) break;
                var press = new Input();
                var move = new Input();
                var release = new Input();
                press.Data.Mouse.Flags = 2;
                release.Data.Mouse.Flags = 4;
                move.Data.Mouse.Flags = 0xC001;
                move.Data.Mouse.X = (int)(((command.destination.x - GetSystemMetrics(76)) + 0.5) * 65536 / GetSystemMetrics(78));
                move.Data.Mouse.Y = (int)(((command.destination.y - GetSystemMetrics(77)) + 0.5) * 65536 / GetSystemMetrics(79));
                SendInput(3, new[] { press, move, release }, Marshal.SizeOf(typeof(Input)));
                break;
        }
    }
    private static void Main()
    {
        SetProcessDpiAwarenessContext(new IntPtr(-4));
        Console.InputEncoding = new UTF8Encoding(false);
        var parser = new JavaScriptSerializer { MaxJsonLength = 4096, RecursionLimit = 8 };
        string line;
        while ((line = Console.ReadLine()) != null)
        {
            if (line.Length == 0 || line.Length > 4096) continue;
            try
            {
                var command = parser.Deserialize<Command>(line);
                if (command != null) Apply(command);
            }
            catch (ArgumentException) { }
            catch (InvalidOperationException) { }
        }
    }
}
