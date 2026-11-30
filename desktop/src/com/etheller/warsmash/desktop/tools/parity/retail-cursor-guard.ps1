# Keeps retail Warcraft III from holding the mouse while a parity run is in progress.
# WC3 confines the cursor to its window (ClipCursor) while that window is active. Retail needs neither focus
# nor input during a run (-nowfpause keeps it running in the background; the loading-screen key is posted to
# the window), so whenever its window becomes the foreground window, focus goes back to the window the user
# was last using, and a clip left behind while WC3 is in the background is released.
# Prints READY once it has noted the current foreground window; runs until it is killed.
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public class W3CursorGuard {
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
  [DllImport("user32.dll")] public static extern IntPtr FindWindow(string cls, string title);
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] public static extern bool ClipCursor(IntPtr rect);
  [DllImport("user32.dll")] public static extern bool GetClipCursor(out RECT rect);
  [DllImport("user32.dll")] public static extern int GetSystemMetrics(int index);
  [DllImport("user32.dll")] public static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extra);
  public static bool Clipped() {
    RECT r;
    if (!GetClipCursor(out r)) return false;
    int x = GetSystemMetrics(76), y = GetSystemMetrics(77), w = GetSystemMetrics(78), h = GetSystemMetrics(79);
    return r.Left > x || r.Top > y || r.Right < x + w || r.Bottom < y + h;
  }
  public static void GiveBack(IntPtr to) {
    // a background process may only change the foreground window right after input: tap Alt first
    keybd_event(0x12, 0, 0, UIntPtr.Zero);
    keybd_event(0x12, 0, 2, UIntPtr.Zero);
    SetForegroundWindow(to);
  }
}
'@
$userWindow = [W3CursorGuard]::GetForegroundWindow()
[Console]::Out.WriteLine('READY')
[Console]::Out.Flush()
while ($true) {
  $wc3 = [W3CursorGuard]::FindWindow('OsWindow', 'Warcraft III')
  $fg = [W3CursorGuard]::GetForegroundWindow()
  if ($fg -ne [IntPtr]::Zero -and $fg -ne $wc3) {
    $userWindow = $fg
  }
  if ($wc3 -ne [IntPtr]::Zero) {
    if ($fg -eq $wc3 -and [W3CursorGuard]::IsWindow($userWindow) -and [W3CursorGuard]::IsWindowVisible($userWindow)) {
      [W3CursorGuard]::GiveBack($userWindow)
      Start-Sleep -Milliseconds 30
    }
    if ([W3CursorGuard]::GetForegroundWindow() -ne $wc3 -and [W3CursorGuard]::Clipped()) {
      [W3CursorGuard]::ClipCursor([IntPtr]::Zero) | Out-Null
    }
  }
  Start-Sleep -Milliseconds 50
}
