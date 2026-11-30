# TorTunnel.KillSwitch.ps1
# VeylRoute Nexus system-wide kill switch using Windows Filtering Platform (WFP).
# Windows PowerShell 5.1+. Original implementation; WFP constants from the public Windows SDK.
#
# Design (same principle as WireGuard for Windows and other VPN kill switches):
#  - One dedicated sublayer holds a BLOCK-everything filter at the ALE connect layers.
#  - Higher-weight PERMIT filters in the same sublayer allow only: the Wintun tunnel
#    interface, loopback, the configured bridge IPs (Tor transport), DHCP, explicitly
#    excluded apps, and optionally private LAN ranges.
#  - Windows Firewall allow rules live in another sublayer and cannot override this
#    block, so a crashed tunnel cannot silently fall back to the physical connection.
#  - Filters are NOT persistent: a reboot always restores normal networking.
#  - Filter keys are deterministic, so Stop and Emergency Reset can remove every filter
#    even if the session-state file is lost.

Set-StrictMode -Version 2.0
$script:TTKillSwitchNativeLoaded = $false

function Initialize-TTKillSwitchNative {
    if ($script:TTKillSwitchNativeLoaded) { return }
    if ('VeylRouteNative.WfpKillSwitch' -as [type]) { $script:TTKillSwitchNativeLoaded = $true; return }
    $source = @'
using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;

namespace VeylRouteNative
{
    public static class WfpKillSwitch
    {
        private const uint RPC_C_AUTHN_WINNT = 10;
        private const int FWP_UINT8 = 1, FWP_UINT16 = 2, FWP_UINT32 = 3, FWP_UINT64 = 4;
        private const int FWP_BYTE_BLOB_TYPE = 12, FWP_V4_ADDR_MASK = 0x100, FWP_V6_ADDR_MASK = 0x101;
        private const int FWP_MATCH_EQUAL = 0, FWP_MATCH_FLAGS_ALL_SET = 6;
        private const uint FWP_ACTION_BLOCK = 0x1001, FWP_ACTION_PERMIT = 0x1002;
        private const uint FWP_CONDITION_FLAG_IS_LOOPBACK = 0x1;
        private const uint FWP_E_FILTER_NOT_FOUND = 0x80320003, FWP_E_SUBLAYER_NOT_FOUND = 0x80320007, FWP_E_NOT_FOUND = 0x80320008;
        public const int MaxFilters = 256;

        private static readonly Guid LAYER_CONNECT_V4 = new Guid("c38d57d1-05a7-4c33-904f-7fbceee60e82");
        private static readonly Guid LAYER_CONNECT_V6 = new Guid("4a72393b-319f-44bc-84c3-ba54dcb3b6b4");
        private static readonly Guid COND_LOCAL_INTERFACE = new Guid("4cd62a49-59c3-4969-b7f3-bda5d32890a4");
        private static readonly Guid COND_REMOTE_ADDRESS = new Guid("b235ae9a-1d64-49b8-a44c-5ff3d9095045");
        private static readonly Guid COND_REMOTE_PORT = new Guid("c35a604d-d22b-4e1a-91b4-68f674ee674b");
        private static readonly Guid COND_PROTOCOL = new Guid("3971ef2b-623e-4f9a-8cb1-6e79b806b9a7");
        private static readonly Guid COND_FLAGS = new Guid("632ce23b-5167-435c-86d7-e903684aa80c");
        private static readonly Guid COND_APP_ID = new Guid("d78e1e87-8644-4ea5-9437-d809ecefc971");

        // Fixed identities owned by VeylRoute Nexus. Filter keys are FilterKeyBase with the
        // last two bytes replaced by the filter index.
        public static readonly Guid SublayerKey = new Guid("6a0f3c52-8d7e-4b9a-9c31-5e2a7d40b100");
        private static readonly byte[] FilterKeyBase = new Guid("6a0f3c52-8d7e-4b9a-9c31-5e2a7d410000").ToByteArray();

        [StructLayout(LayoutKind.Sequential)] private struct FWP_BYTE_BLOB { public uint size; public IntPtr data; }
        [StructLayout(LayoutKind.Explicit)] private struct VALUE_UNION {
            [FieldOffset(0)] public byte uint8; [FieldOffset(0)] public ushort uint16;
            [FieldOffset(0)] public uint uint32; [FieldOffset(0)] public IntPtr ptr; }
        [StructLayout(LayoutKind.Sequential)] private struct FWP_VALUE0 { public int type; public VALUE_UNION value; }
        [StructLayout(LayoutKind.Sequential)] private struct FWPM_FILTER_CONDITION0 { public Guid fieldKey; public int matchType; public FWP_VALUE0 conditionValue; }
        [StructLayout(LayoutKind.Sequential)] private struct FWPM_DISPLAY_DATA0 { public IntPtr name; public IntPtr description; }
        [StructLayout(LayoutKind.Sequential)] private struct FWPM_SUBLAYER0 {
            public Guid subLayerKey; public FWPM_DISPLAY_DATA0 displayData; public uint flags;
            public IntPtr providerKey; public FWP_BYTE_BLOB providerData; public ushort weight; }
        [StructLayout(LayoutKind.Sequential)] private struct FWPM_ACTION0 { public uint type; public Guid filterType; }
        [StructLayout(LayoutKind.Explicit)] private struct CONTEXT_UNION { [FieldOffset(0)] public ulong rawContext; [FieldOffset(0)] public Guid providerContextKey; }
        [StructLayout(LayoutKind.Sequential)] private struct FWPM_FILTER0 {
            public Guid filterKey; public FWPM_DISPLAY_DATA0 displayData; public uint flags;
            public IntPtr providerKey; public FWP_BYTE_BLOB providerData; public Guid layerKey; public Guid subLayerKey;
            public FWP_VALUE0 weight; public uint numFilterConditions; public IntPtr filterCondition;
            public FWPM_ACTION0 action; public CONTEXT_UNION context; public IntPtr reserved;
            public ulong filterId; public FWP_VALUE0 effectiveWeight; }
        [StructLayout(LayoutKind.Sequential)] private struct FWP_V4_ADDR_AND_MASK { public uint addr; public uint mask; }
        [StructLayout(LayoutKind.Sequential)] private struct FWP_V6_ADDR_AND_MASK {
            [MarshalAs(UnmanagedType.ByValArray, SizeConst = 16)] public byte[] addr; public byte prefixLength; }

        [DllImport("fwpuclnt.dll", ExactSpelling = true, CharSet = CharSet.Unicode)]
        private static extern uint FwpmEngineOpen0(string serverName, uint authnService, IntPtr authIdentity, IntPtr session, out IntPtr engineHandle);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmEngineClose0(IntPtr engineHandle);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmTransactionBegin0(IntPtr engineHandle, uint flags);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmTransactionCommit0(IntPtr engineHandle);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmTransactionAbort0(IntPtr engineHandle);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmSubLayerAdd0(IntPtr engineHandle, ref FWPM_SUBLAYER0 subLayer, IntPtr sd);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmSubLayerDeleteByKey0(IntPtr engineHandle, ref Guid key);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmFilterAdd0(IntPtr engineHandle, ref FWPM_FILTER0 filter, IntPtr sd, out ulong id);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmFilterDeleteByKey0(IntPtr engineHandle, ref Guid key);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern uint FwpmFilterGetByKey0(IntPtr engineHandle, ref Guid key, out IntPtr filter);
        [DllImport("fwpuclnt.dll", ExactSpelling = true, CharSet = CharSet.Unicode)] private static extern uint FwpmGetAppIdFromFileName0(string fileName, out IntPtr appId);
        [DllImport("fwpuclnt.dll", ExactSpelling = true)] private static extern void FwpmFreeMemory0(ref IntPtr p);
        [DllImport("iphlpapi.dll", ExactSpelling = true)] private static extern uint ConvertInterfaceIndexToLuid(uint interfaceIndex, out ulong interfaceLuid);

        private static void Check(uint rc, string op) { if (rc != 0) throw new InvalidOperationException(op + " failed with 0x" + rc.ToString("X8") + "."); }

        public static Guid FilterKey(int index)
        {
            if (index < 0 || index >= MaxFilters) throw new ArgumentOutOfRangeException("index");
            byte[] b = (byte[])FilterKeyBase.Clone();
            b[14] = (byte)(index >> 8); b[15] = (byte)index;
            return new Guid(b);
        }

        private static uint HostOrderV4(IPAddress ip)
        {
            byte[] b = ip.GetAddressBytes();
            if (b.Length != 4) throw new ArgumentException("IPv4 address required.");
            return ((uint)b[0] << 24) | ((uint)b[1] << 16) | ((uint)b[2] << 8) | b[3];
        }

        // Unmanaged allocations live until the transaction completes.
        private sealed class Builder : IDisposable
        {
            public readonly List<IntPtr> Memory = new List<IntPtr>();
            public readonly List<IntPtr> AppIds = new List<IntPtr>();
            public IntPtr Alloc(int size) { IntPtr p = Marshal.AllocHGlobal(size); Memory.Add(p); return p; }
            public IntPtr Str(string s) { IntPtr p = Marshal.StringToHGlobalUni(s); Memory.Add(p); return p; }
            public IntPtr Put<T>(T value) where T : struct { IntPtr p = Alloc(Marshal.SizeOf(typeof(T))); Marshal.StructureToPtr(value, p, false); return p; }
            public void Dispose()
            {
                foreach (IntPtr p in Memory) Marshal.FreeHGlobal(p);
                for (int i = 0; i < AppIds.Count; i++) { IntPtr a = AppIds[i]; FwpmFreeMemory0(ref a); }
            }
        }

        private static FWPM_FILTER_CONDITION0 Cond(Guid key, int match, int type, IntPtr ptr, uint u32)
        {
            FWPM_FILTER_CONDITION0 c = new FWPM_FILTER_CONDITION0();
            c.fieldKey = key; c.matchType = match; c.conditionValue.type = type;
            if (ptr != IntPtr.Zero) c.conditionValue.value.ptr = ptr; else c.conditionValue.value.uint32 = u32;
            return c;
        }

        private static void AddFilter(IntPtr engine, Builder mem, ref int index, Guid layer, string name, uint action, byte weight, FWPM_FILTER_CONDITION0[] conditions)
        {
            FWPM_FILTER0 f = new FWPM_FILTER0();
            f.filterKey = FilterKey(index++);
            f.displayData.name = mem.Str("VeylRoute Nexus kill switch: " + name);
            f.displayData.description = mem.Str("Temporary. Removed on Disconnect, Recover, Emergency Reset or reboot.");
            f.flags = 0; // not persistent
            f.layerKey = layer;
            f.subLayerKey = SublayerKey;
            f.weight.type = FWP_UINT8; f.weight.value.uint8 = weight;
            f.action.type = action;
            if (conditions.Length > 0)
            {
                int size = Marshal.SizeOf(typeof(FWPM_FILTER_CONDITION0));
                IntPtr array = mem.Alloc(size * conditions.Length);
                for (int i = 0; i < conditions.Length; i++) Marshal.StructureToPtr(conditions[i], IntPtr.Add(array, size * i), false);
                f.numFilterConditions = (uint)conditions.Length; f.filterCondition = array;
            }
            ulong id;
            Check(FwpmFilterAdd0(engine, ref f, IntPtr.Zero, out id), "FwpmFilterAdd0(" + name + ")");
        }

        /// <summary>Installs the kill switch in one WFP transaction. With dryRun the
        /// transaction is validated by WFP and then aborted, so nothing is applied.</summary>
        public static int Install(uint tunnelIfIndex, string[] bridgeIPv4, string[] excludedApps, bool allowLan, bool dryRun)
        {
            if (bridgeIPv4 == null) bridgeIPv4 = new string[0];
            if (excludedApps == null) excludedApps = new string[0];
            IntPtr engine = IntPtr.Zero;
            bool inTxn = false;
            using (Builder mem = new Builder())
            {
                try
                {
                    Check(FwpmEngineOpen0(null, RPC_C_AUTHN_WINNT, IntPtr.Zero, IntPtr.Zero, out engine), "FwpmEngineOpen0");
                    Check(FwpmTransactionBegin0(engine, 0), "FwpmTransactionBegin0"); inTxn = true;

                    FWPM_SUBLAYER0 sub = new FWPM_SUBLAYER0();
                    sub.subLayerKey = SublayerKey;
                    sub.displayData.name = mem.Str("VeylRoute Nexus kill switch");
                    sub.displayData.description = mem.Str("Blocks traffic outside the Tor tunnel while connected.");
                    sub.flags = 0; sub.weight = 0xFFFF;
                    Check(FwpmSubLayerAdd0(engine, ref sub, IntPtr.Zero), "FwpmSubLayerAdd0");

                    ulong luid;
                    Check(ConvertInterfaceIndexToLuid(tunnelIfIndex, out luid), "ConvertInterfaceIndexToLuid");
                    IntPtr luidPtr = mem.Alloc(8); Marshal.WriteInt64(luidPtr, unchecked((long)luid));

                    int index = 0;
                    Guid[] layers = new Guid[] { LAYER_CONNECT_V4, LAYER_CONNECT_V6 };
                    foreach (Guid layer in layers)
                    {
                        bool v4 = layer == LAYER_CONNECT_V4;
                        string fam = v4 ? " (IPv4)" : " (IPv6)";
                        AddFilter(engine, mem, ref index, layer, "permit tunnel" + fam, FWP_ACTION_PERMIT, 15,
                            new[] { Cond(COND_LOCAL_INTERFACE, FWP_MATCH_EQUAL, FWP_UINT64, luidPtr, 0) });
                        AddFilter(engine, mem, ref index, layer, "permit loopback" + fam, FWP_ACTION_PERMIT, 14,
                            new[] { Cond(COND_FLAGS, FWP_MATCH_FLAGS_ALL_SET, FWP_UINT32, IntPtr.Zero, FWP_CONDITION_FLAG_IS_LOOPBACK) });
                        foreach (string path in excludedApps)
                        {
                            string full = Path.GetFullPath(path);
                            if (!File.Exists(full)) throw new FileNotFoundException("Excluded application was not found.", full);
                            IntPtr appId;
                            Check(FwpmGetAppIdFromFileName0(full, out appId), "FwpmGetAppIdFromFileName0");
                            mem.AppIds.Add(appId);
                            AddFilter(engine, mem, ref index, layer, "permit excluded app " + Path.GetFileName(full) + fam, FWP_ACTION_PERMIT, 13,
                                new[] { Cond(COND_APP_ID, FWP_MATCH_EQUAL, FWP_BYTE_BLOB_TYPE, appId, 0) });
                        }
                        // DHCP keeps the physical lease alive (UDP to server port 67 / 547).
                        AddFilter(engine, mem, ref index, layer, "permit DHCP" + fam, FWP_ACTION_PERMIT, 12, new[] {
                            Cond(COND_PROTOCOL, FWP_MATCH_EQUAL, FWP_UINT8, IntPtr.Zero, 17),
                            Cond(COND_REMOTE_PORT, FWP_MATCH_EQUAL, FWP_UINT16, IntPtr.Zero, v4 ? 67u : 547u) });
                        if (v4)
                        {
                            foreach (string text in bridgeIPv4)
                            {
                                IPAddress ip;
                                if (!IPAddress.TryParse(text, out ip) || ip.AddressFamily != AddressFamily.InterNetwork) throw new ArgumentException("Invalid bridge IPv4: " + text);
                                AddFilter(engine, mem, ref index, layer, "permit Tor bridge " + text, FWP_ACTION_PERMIT, 12,
                                    new[] { Cond(COND_REMOTE_ADDRESS, FWP_MATCH_EQUAL, FWP_UINT32, IntPtr.Zero, HostOrderV4(ip)) });
                            }
                            if (allowLan)
                            {
                                string[][] nets = new string[][] {
                                    new[] {"10.0.0.0","255.0.0.0"}, new[] {"172.16.0.0","255.240.0.0"}, new[] {"192.168.0.0","255.255.0.0"},
                                    new[] {"169.254.0.0","255.255.0.0"}, new[] {"224.0.0.0","240.0.0.0"}, new[] {"255.255.255.255","255.255.255.255"} };
                                foreach (string[] n in nets)
                                {
                                    FWP_V4_ADDR_AND_MASK m = new FWP_V4_ADDR_AND_MASK();
                                    m.addr = HostOrderV4(IPAddress.Parse(n[0])); m.mask = HostOrderV4(IPAddress.Parse(n[1]));
                                    AddFilter(engine, mem, ref index, layer, "permit LAN " + n[0] + fam, FWP_ACTION_PERMIT, 11,
                                        new[] { Cond(COND_REMOTE_ADDRESS, FWP_MATCH_EQUAL, FWP_V4_ADDR_MASK, mem.Put(m), 0) });
                                }
                            }
                        }
                        else if (allowLan)
                        {
                            string[][] nets = new string[][] { new[] {"fe80::","10"}, new[] {"fc00::","7"}, new[] {"ff00::","8"} };
                            foreach (string[] n in nets)
                            {
                                FWP_V6_ADDR_AND_MASK m = new FWP_V6_ADDR_AND_MASK();
                                m.addr = IPAddress.Parse(n[0]).GetAddressBytes(); m.prefixLength = byte.Parse(n[1]);
                                AddFilter(engine, mem, ref index, layer, "permit LAN " + n[0] + "/" + n[1] + fam, FWP_ACTION_PERMIT, 11,
                                    new[] { Cond(COND_REMOTE_ADDRESS, FWP_MATCH_EQUAL, FWP_V6_ADDR_MASK, mem.Put(m), 0) });
                            }
                        }
                        AddFilter(engine, mem, ref index, layer, "block everything else" + fam, FWP_ACTION_BLOCK, 0, new FWPM_FILTER_CONDITION0[0]);
                    }

                    if (dryRun) { Check(FwpmTransactionAbort0(engine), "FwpmTransactionAbort0"); inTxn = false; }
                    else { Check(FwpmTransactionCommit0(engine), "FwpmTransactionCommit0"); inTxn = false; }
                    return index;
                }
                finally
                {
                    if (inTxn && engine != IntPtr.Zero) FwpmTransactionAbort0(engine);
                    if (engine != IntPtr.Zero) FwpmEngineClose0(engine);
                }
            }
        }

        /// <summary>Removes every VeylRoute kill-switch filter and the sublayer. Idempotent.</summary>
        public static int Remove()
        {
            IntPtr engine = IntPtr.Zero;
            int removed = 0;
            try
            {
                Check(FwpmEngineOpen0(null, RPC_C_AUTHN_WINNT, IntPtr.Zero, IntPtr.Zero, out engine), "FwpmEngineOpen0");
                for (int i = 0; i < MaxFilters; i++)
                {
                    Guid key = FilterKey(i);
                    uint rc = FwpmFilterDeleteByKey0(engine, ref key);
                    if (rc == 0) removed++;
                    else if (rc != FWP_E_FILTER_NOT_FOUND && rc != FWP_E_NOT_FOUND) Check(rc, "FwpmFilterDeleteByKey0");
                }
                Guid sub = SublayerKey;
                uint src = FwpmSubLayerDeleteByKey0(engine, ref sub);
                if (src != 0 && src != FWP_E_SUBLAYER_NOT_FOUND && src != FWP_E_NOT_FOUND) Check(src, "FwpmSubLayerDeleteByKey0");
                return removed;
            }
            finally { if (engine != IntPtr.Zero) FwpmEngineClose0(engine); }
        }

        /// <summary>Number of VeylRoute kill-switch filters currently installed.</summary>
        public static int Count()
        {
            IntPtr engine = IntPtr.Zero;
            int count = 0;
            try
            {
                Check(FwpmEngineOpen0(null, RPC_C_AUTHN_WINNT, IntPtr.Zero, IntPtr.Zero, out engine), "FwpmEngineOpen0");
                for (int i = 0; i < MaxFilters; i++)
                {
                    Guid key = FilterKey(i);
                    IntPtr f;
                    uint rc = FwpmFilterGetByKey0(engine, ref key, out f);
                    if (rc == 0) { count++; FwpmFreeMemory0(ref f); }
                    else if (rc != FWP_E_FILTER_NOT_FOUND && rc != FWP_E_NOT_FOUND) Check(rc, "FwpmFilterGetByKey0");
                }
                return count;
            }
            finally { if (engine != IntPtr.Zero) FwpmEngineClose0(engine); }
        }
    }
}
'@
    Add-Type -TypeDefinition $source -Language CSharp -ErrorAction Stop
    $script:TTKillSwitchNativeLoaded = $true
}

function Install-TTKillSwitch {
    param(
        [Parameter(Mandatory=$true)][int]$TunnelInterfaceIndex,
        [string[]]$BridgeIPv4 = @(),
        [string[]]$ExcludedAppPaths = @(),
        [bool]$AllowLan = $true,
        [switch]$DryRun
    )
    Initialize-TTKillSwitchNative
    return [VeylRouteNative.WfpKillSwitch]::Install([uint32]$TunnelInterfaceIndex, [string[]]@($BridgeIPv4), [string[]]@($ExcludedAppPaths), $AllowLan, [bool]$DryRun)
}

function Remove-TTKillSwitch {
    Initialize-TTKillSwitchNative
    return [VeylRouteNative.WfpKillSwitch]::Remove()
}

function Get-TTKillSwitchFilterCount {
    Initialize-TTKillSwitchNative
    return [VeylRouteNative.WfpKillSwitch]::Count()
}
