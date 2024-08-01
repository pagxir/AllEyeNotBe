package net.cachefiles.walleye;

public class NotBeVPN {
    public static final int TYPE_ICMP = 1;
    public static final int TYPE_DGRAM = 17;
    public static final int TYPE_IPV6 = 41;

    public static native int vpn_alloc(int type);
    public static native int vpn_free(int channel);
    public static native int vpn_loop_main(int channel, int tunfd);
    public static native int vpn_get_pendingfds(int channel, int[] fds);
    public static native int vpn_get_statistics(int channel, int[] fds);
    public static native int vpn_set_server(int channel, String server);
    public static native int vpn_set_dns_shell(String server);
    public static native int vpn_run_cmd_shell(String server);
    public static native int vpn_set_powersave(int channel, boolean save);
    public static native int vpn_set_disconnect(int channel);
    public static native int vpn_set_lostlink(int channel);

    static {
        System.loadLibrary("pvpn_jni");
    }
}