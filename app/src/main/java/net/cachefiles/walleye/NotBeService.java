package net.cachefiles.walleye;

import static android.system.OsConstants.AF_INET;
import static android.system.OsConstants.AF_INET6;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkRequest;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.VpnService;
import android.os.Handler;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.channels.SocketChannel;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public class NotBeService extends VpnService {

    private IBinder mBinder = new INotBeAidlInterface.Stub() {
        @Override
        public void basicTypes(int anInt, long aLong, boolean aBoolean, float aFloat, double aDouble, String aString) throws RemoteException {

        }

        @Override
        public boolean connected() {
            return mNeedEstablish;
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        // TODO: Return the communication channel to the service.
        return mBinder;
    }

    private volatile boolean mQuited = false;
    private volatile boolean isIP6 = false;
    private boolean mIsRunning = false;
    private boolean mIsScreenOn = false;

    private boolean mNeedTeardown = false;
    private boolean mNeedEstablish = false;
    private boolean mBootEstablish = false;

    private Thread mThread = null;
    private Thread mDataStallThread = null;
    private Handler mHandler = null;
    private boolean mDataStallTigger = false;
    private ConnectivityManager mManager = null;

    private int mLinkId = -1;
    private int mLinkType = NotBeVPN.TYPE_DGRAM;
    private volatile String mLinkServer = "114.215.99.157";
    private volatile String mLinkDomain = null;
    private String mPingServer = "180.101.50.188";
    private final static String LOG_TAG = "NotBeService";
    private AlarmManager mAlarmManager = null;

    protected static final String INTENT_DATA_STALL_ALARM =
            "com.android.internal.telephony.data-stall";

    protected static final String INTENT_DOZE_ALARM =
            "net.cachefiles.net.internal.doze-maintain";

    protected static final String INTENT_FREEZE_ALARM =
            "net.cachefiles.net.internal.freeze-maintain";

    private int mDelayTimes = 0;
    private static final int mDelayInMs = 60 * 1000 * 27;
    private static PendingIntent mDozeAlarmIntent = null;
    private static PendingIntent mFreezeAlarmIntent = null;

    static String blackPackages = "com.taobao.idlefish";

    // am start-activity -a com.oasisfeng.island.action.FREEZE --ez always true
    // -d packages:com.taobao.idlefish --es caller test android/com.android.internal.app.ForwardIntentToManagedProfile

    static private void FreezeOrResume(Context context, boolean resume) {
        final Intent e = new Intent("dummy").setPackage(context.getPackageName());

        Intent freezeIntent = new Intent("com.oasisfeng.island.action.".concat(resume? "UNFREEZE": "FREEZE"));
        freezeIntent.putExtra("always", true);

        freezeIntent.setData(Uri.fromParts("packages", blackPackages, null));
        freezeIntent.putExtra("caller", PendingIntent.getBroadcast(context, 0x10001, e, PendingIntent.FLAG_IMMUTABLE));
        freezeIntent.setComponent(new ComponentName("android", "com.android.internal.app.ForwardIntentToManagedProfile"));
        freezeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        if (!blackPackages.isEmpty())
            context.startActivity(freezeIntent);

        if (resume)
            Log.d(LOG_TAG, "enable idle fish " + blackPackages);
        else
            Log.d(LOG_TAG, "disable idle fish " + blackPackages);
    }

    private BroadcastReceiver mWalleyeMonitor = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();

            if (action.equals(Intent.ACTION_SCREEN_OFF)) {
                Log.d(LOG_TAG, "Screen Off");
                mIsScreenOn = false;
                NotBeVPN.vpn_set_powersave(-1, true);
                mAlarmManager.set(AlarmManager.ELAPSED_REALTIME,
                        SystemClock.elapsedRealtime() + mDelayInMs, mDozeAlarmIntent);
                mAlarmManager.set(AlarmManager.ELAPSED_REALTIME,
                        SystemClock.elapsedRealtime() + 1000 * 27, mFreezeAlarmIntent);
                mDelayTimes = 0;
            } else if (action.equals(Intent.ACTION_SCREEN_ON)) {
                Log.d(LOG_TAG, "Screen On");
                mIsScreenOn = true;
                NotBeVPN.vpn_set_powersave(-1, false);
                synchronized (mDataStallThread) {
                    if (mDataStallTigger) mDataStallThread.notify();
                }
                mAlarmManager.cancel(mDozeAlarmIntent);
                mAlarmManager.cancel(mFreezeAlarmIntent);
            } else if (action.equals(INTENT_FREEZE_ALARM)) {
                Log.d(LOG_TAG, "auto freeze stupid package " + blackPackages);
                FreezeOrResume(context, mIsScreenOn);
                mAlarmManager.cancel(mFreezeAlarmIntent);
            } else if (action.equals(INTENT_DOZE_ALARM)) {
                if (!mIsScreenOn) {
                    Log.d(LOG_TAG, "Doze maintain");
                    NotBeVPN.vpn_set_powersave(-1, false);
                    /*
                    mAlarmManager.set(AlarmManager.ELAPSED_REALTIME,
                            SystemClock.elapsedRealtime() + mDelayInMs * (1 << mDelayTimes), mDozeAlarmIntent);
                    if (mDelayTimes < 10) {
                        mDelayTimes++;
                    }
                    */
                }
                mAlarmManager.cancel(mDozeAlarmIntent);
            } else if (action.equals(INTENT_DATA_STALL_ALARM)) {
                Log.d(LOG_TAG, "data stall trigger");
                synchronized (mDataStallThread) {
                    mDataStallTigger = true;
                    mDataStallThread.notify();
                }

                synchronized (NotBeService.this) {
                    NotBeService.this.notify();
                }
            }
        }
    };

	final ConnectivityManager.NetworkCallback mCallback = new ConnectivityManager.NetworkCallback() {
        Map<String, String> stringMap = new HashMap<>();
        Map<String, Integer> preferMap = new HashMap<>();

        @Override
        public void onAvailable(Network network) {
            super.onAvailable(network);
			String netId = network.toString();
            Log.d(LOG_TAG, "NetworkStateCallback.onAvailable " + netId);

            LinkProperties linkProperties = mManager.getLinkProperties(network);
            if (linkProperties == null) {
                return;
            }

            List<InetAddress> servers = linkProperties.getDnsServers();
            if (servers == null) {
                return;
            }

            preferMap.put(netId, mManager.getMultipathPreference(network));
            for (InetAddress server : servers) {
                if (server instanceof Inet4Address) {
                    stringMap.put(netId, server.getHostAddress());
                }
            }

            synchronized (mDataStallThread) {
                mDataStallThread.notify();
            }

            synchronized(NotBeService.this) {
                NotBeService.this.notify();
            }
        }

        @Override
        public void onLost(Network network) {
            super.onLost(network);
			String netId = network.toString();
            Log.d(LOG_TAG, "NetworkStateCallback.onLost " + netId);

            stringMap.remove(netId);
            preferMap.remove(netId);

            String  prefName = "";
            Integer prefValue = 0;
            for (Map.Entry<String, Integer> entry : preferMap.entrySet()) {
				Log.d(LOG_TAG, "key: " + entry.getKey() + " value: " + entry.getValue());
                if (prefValue < entry.getValue()) {
                    prefValue = entry.getValue();
                    prefName = entry.getKey();
                }
            }

            if (prefValue != 0) {
                System.setProperty("DNS_SHELL", stringMap.get(prefName));
                NotBeVPN.vpn_set_dns_shell(stringMap.get(prefName));
            }
        }

        @Override
        public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
            super.onCapabilitiesChanged(network, capabilities);
			String netId = network.toString();
            Log.d(LOG_TAG, "NetworkStateCallback.onCapabilitiesChanged " + netId);

            LinkProperties linkProperties = mManager.getLinkProperties(network);
            if (linkProperties == null) {
                return;
            }

            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_FOREGROUND)) {
                Log.d(LOG_TAG, "NetworkStateCallback.onCapabilitiesChanged no NET_CAPABILITY_FOREGROUND");
                return;
            }

            List<InetAddress> servers = linkProperties.getDnsServers();
            if (servers == null) {
                return;
            }

            preferMap.put(netId, mManager.getMultipathPreference(network));
            for (InetAddress server : servers) {
                if (server instanceof Inet4Address) {
                    stringMap.put(linkProperties.getInterfaceName(), server.getHostAddress());
                }
            }

            String  prefName = "";
            Integer prefValue = 0;
            for (Map.Entry<String, Integer> entry : preferMap.entrySet()) {
				Log.d(LOG_TAG, "key: " + entry.getKey() + " value: " + entry.getValue());
                if (prefValue < entry.getValue()) {
                    prefValue = entry.getValue();
                    prefName = entry.getKey();
                }
            }

            if (prefValue != 0) {
                System.setProperty("DNS_SHELL", stringMap.get(prefName));
                NotBeVPN.vpn_set_dns_shell(stringMap.get(prefName));
            }

            synchronized (mDataStallThread) {
                mDataStallThread.notify();
            }

            synchronized(NotBeService.this) {
                NotBeService.this.notify();
            }
        }
    };

    @Override
    public void onCreate( ) {
        Intent intent = new Intent(INTENT_DOZE_ALARM);
        mDozeAlarmIntent = PendingIntent.getBroadcast(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);

        intent = new Intent(INTENT_FREEZE_ALARM);
        mFreezeAlarmIntent = PendingIntent.getBroadcast(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);

        mAlarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);

        mManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        mHandler = new Handler();

        mDataStallThread = new Thread(mDataStallAvoid);
        mDataStallThread.start();

        mThread = new Thread(new Runnable() {
            @Override
            public void run() {
                NotBeService.this.run();
            }
        });

        mQuited = false;
        mThread.start();

        NetworkRequest networkRequest = new NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_FOREGROUND)
            .build();
        mManager.registerNetworkCallback(networkRequest, mCallback);

        Log.d(LOG_TAG, "onCreate");
        IntentFilter filter = new IntentFilter();
        filter.addAction(INTENT_DATA_STALL_ALARM);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(INTENT_FREEZE_ALARM);
        filter.addAction(INTENT_DOZE_ALARM);
        registerReceiver(mWalleyeMonitor, filter, RECEIVER_EXPORTED);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String Server = null;
        boolean isNeedTeardown = false;
        boolean isNeedEstablish = false;

        if (intent != null) {
            isNeedEstablish = intent.getBooleanExtra("ESTABLISH", mBootEstablish);
            isNeedTeardown = intent.getBooleanExtra("TEARDOWN", false);
            Server = intent.getStringExtra("SERVER");
        }

        Log.d(LOG_TAG, "onStartCommand enter teardown/" + isNeedTeardown + " establish/" + isNeedEstablish);
        synchronized (this) {
            mNeedEstablish = isNeedEstablish;
            mBootEstablish = false;
            mNeedTeardown = isNeedTeardown;
            loadServerProfile(Server);
            this.notify();
        }

        if (isNeedTeardown) {
            NotBeVPN.vpn_set_disconnect(mLinkId);
        }

        try {
            FileInputStream fsin = this.openFileInput("idlefish.conf");
            BufferedReader reader = new BufferedReader(new InputStreamReader(fsin));

            String line, split = "";
            StringBuffer builder = new StringBuffer();
            while ((line = reader.readLine()) != null) {
                if (line.matches("^ *#")) {
                    continue;
                }

                String strip = line.replaceAll("#.*", "")
                        .replaceFirst("^ *", "")
                        .replaceAll(" *$", "");
                if (!strip.isEmpty()) {
                    builder.append(split);
                    builder.append(strip);
                    split = ",";
                }
            }
            reader.close();
            fsin.close();
            blackPackages = builder.toString();
        } catch (IOException e) {

        }

        return START_STICKY;
    }

    private void loadServerProfile(String server) {
        if (server != null) {
            Log.d(LOG_TAG, "loadServerProfile enter");
            if (server.startsWith("udp://")) {
                mLinkType = NotBeVPN.TYPE_DGRAM;
                mLinkDomain = server.substring(6);
            } else if (server.startsWith("udp6://")) {
                mLinkType = NotBeVPN.TYPE_IPV6;
                mLinkDomain = server.substring(7);
                isIP6 = true;
            } else if (server.startsWith("raw://")) {
                mLinkType = NotBeVPN.TYPE_ICMP;
                mLinkDomain = server.substring(6);
            }
        }
        return;
    }


    @Override
    public void onRevoke () {
        Log.d(LOG_TAG, "onRevoke enter");

        synchronized (this) {
            NotBeVPN.vpn_set_disconnect(mLinkId);
            mNeedEstablish = false;
            mNeedTeardown = true;
            this.notify();
        }
    }

    @Override
    public void onDestroy() {
        Log.d(LOG_TAG, "onDestroy enter");
        unregisterReceiver(mWalleyeMonitor);
        mManager.unregisterNetworkCallback(mCallback);

        try {
            NotBeVPN.vpn_set_disconnect(mLinkId);
            mQuited = true;

            synchronized (mDataStallThread) {
                mDataStallThread.notify();
            }

            synchronized (NotBeService.this) {
                NotBeService.this.notify();
            }

            mDataStallThread.join();
            mThread.join();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }

    static final String[] externalNetworks = {
            "1.0.0.0/8",
            "2.0.0.0/7",
            "4.0.0.0/6",
            "8.0.0.0/7",
            "11.0.0.0/8",
            "12.0.0.0/6",
            "16.0.0.0/4",
            "32.0.0.0/3",
            "64.0.0.0/3",
            "96.0.0.0/4",
            "112.0.0.0/5",
            "120.0.0.0/6",
            "124.0.0.0/7",
            "126.0.0.0/8",
            "128.0.0.0/3",
            "160.0.0.0/5",
            "168.0.0.0/8",
            "169.0.0.0/9",
            "169.128.0.0/10",
            "169.192.0.0/11",
            "169.224.0.0/12",
            "169.240.0.0/13",
            "169.248.0.0/14",
            "169.252.0.0/15",
            "169.255.0.0/16",
            "170.0.0.0/7",
            "172.0.0.0/12",
            "172.32.0.0/11",
            "172.64.0.0/10",
            "172.128.0.0/9",
            "173.0.0.0/8",
            "174.0.0.0/7",
            "176.0.0.0/4",
            "192.0.0.0/9",
            "192.128.0.0/11",
            "192.160.0.0/13",
            "192.169.0.0/16",
            "192.170.0.0/15",
            "192.172.0.0/14",
            "192.176.0.0/12",
            "192.192.0.0/10",
            "193.0.0.0/8",
            "194.0.0.0/7",
            "196.0.0.0/6",
            "200.0.0.0/5",
            "208.0.0.0/4"
    };

    static InetAddress getAllByName(String domain) throws UnknownHostException {
        InetAddress[] list = InetAddress.getAllByName(domain);

        for (InetAddress item: list) {
            if (item instanceof Inet4Address) {
                return item;
                //} else if (item instanceof Inet6Address) {
                //    if (item.getHostAddress().startsWith("64:")) continue;
                //    return item;
            }
        }

        return null;
    }

    private ParcelFileDescriptor establish() {
        Builder builder = new Builder();
        boolean haveNS = false, haveIP = false, haveSession = true;

        try {
            FileInputStream fsin = this.openFileInput("netif.conf");
            BufferedReader reader = new BufferedReader(new InputStreamReader(fsin));

            String line;
            Log.d(LOG_TAG, "getPackageName=" + this.getPackageName());
            while ((line = reader.readLine()) != null) {

                if (line.matches("^ *#")) {
                    continue;
                }

                String strip = line.replaceAll("#.*", "").replaceFirst("^ *", "");
                String[] args  = strip.split(" ");
                if (strip.startsWith("addSearchDomain")) {
                    if (args.length > 1) { builder.addSearchDomain(args[1]); Log.d(LOG_TAG, "addSearchDomain " + args[1]); }
                } else if (strip.startsWith("setPingServer")) {
                    if (args.length > 1) { mPingServer = args[1]; }
                } else if (strip.startsWith("allowFamily")) {
                    if (args.length > 1 && (args[1] == "inet")) { builder.allowFamily(AF_INET); }
                    if (args.length > 1 && (args[1] == "inet6")) { builder.allowFamily(AF_INET6); }
                } else if (strip.startsWith("allowBypass")) {
                    builder.allowBypass();
                } else if (strip.startsWith("excludeRoute")) {
                    if (args.length > 1) {
                        Log.d("excludeRoute", "prefix = " + args[1]);
                        String[] route_item = args[1].replaceAll("[^0-9a-fA-f:./]", "").split("/");
                    /*
                    if (route_item.length > 1) {
                      builder.excludeRoute(new android.net.IpPrefix(InetAddress.getByName(ipv6Address), 4));
                      Log.d(LOG_TAG, "excludeRoute " + route_item[0] + "/" + Integer.parseInt(route_item[1]));
                      haveRoute = true;
                    }
                    */
                    }
                } else if (strip.startsWith("runCmdShell")) {
                    if (args.length > 1) { NotBeVPN.vpn_run_cmd_shell(strip.replaceFirst("runCmdShell", "")); }
                } else if (strip.startsWith("setDnsShell")) {
                    if (args.length > 1) { NotBeVPN.vpn_set_dns_shell(args[1]); }
                    else {
                        ConnectivityManager manager = mManager;
                        Network network = manager.getActiveNetwork();
                        LinkProperties linkProperties = manager.getLinkProperties(network);

                        Log.d("DnsInfo", "dns = " + linkProperties.getDnsServers());
                        Log.d("DnsInfo", "iface = " + linkProperties.getInterfaceName());
                        if (!"tun0".equals(linkProperties.getInterfaceName())) {
                            List<InetAddress> servers = linkProperties.getDnsServers();
                            if (servers != null) {
                                for (InetAddress server: servers) {
									System.setProperty("DNS_SHELL", server.getHostAddress());
                                    NotBeVPN.vpn_set_dns_shell(server.getHostAddress());
                                }
                            }
                        }
                    }

                } else if (strip.startsWith("addDnsServer")) {
                    if (args.length > 1) { builder.addDnsServer(args[1]); Log.d(LOG_TAG, "addDnsServer " + args[1]); haveNS = true; }
                } else if (strip.startsWith("addAddress")) {
                    if (args.length > 1) {
                        String[] ifconfigs = args[1].split("/");
                        builder.addAddress(ifconfigs[0], ifconfigs.length > 1? Integer.parseInt(ifconfigs[1]): 26);
                        Log.d(LOG_TAG, "addAddress " + args[1]);
                        haveIP = true;
                    }
                } else if (strip.startsWith("setMtu")) {
                    if (args.length > 1) { builder.setMtu(Integer.parseInt(args[1])); Log.d(LOG_TAG, "setMtu " + args[1]); }
                } else if (strip.startsWith("setSession")) {
                    if (args.length > 1) { builder.setSession(args[1]); haveSession = true; Log.d(LOG_TAG, "setSession " + args[1]); }
                }
            }

            reader.close();
            fsin.close();
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }

        if (!haveIP) {
            builder.addAddress("10.2.0.1", 26);
            builder.addRoute("10.2.0.0", 26);
        }

        if (!haveNS) {
            builder.addDnsServer("8.8.8.8");
        }

        if (!haveSession) {
            builder.setSession("LastVPN: " + (mLinkDomain == null ? mLinkServer : mLinkDomain));
        }

        boolean external = false, haveRoute = false;

        try {
            FileInputStream fsin = this.openFileInput("route.conf");
            BufferedReader reader = new BufferedReader(new InputStreamReader(fsin));

            String line;
            while ((line = reader.readLine()) != null) {

                if (line.matches("^ *#")) {
                    continue;
                }

                String strip = line.replaceAll("#.*", "").replaceFirst("^ *", "");
                if (strip.startsWith("external")) {
                    external = true;
                } else if (strip.length() > 0) {
                    String[] route_item = strip.replaceAll("[^0-9a-fA-f:./]", "").split("/");
                    if (route_item.length > 1) {
                        builder.addRoute(route_item[0], Integer.parseInt(route_item[1]));
                        Log.d(LOG_TAG, "addRoute " + route_item[0] + "/" + Integer.parseInt(route_item[1]));
                        haveRoute = true;
                    }
                }
            }

            reader.close();
            fsin.close();

            builder.addDisallowedApplication(this.getPackageName());
        } catch (FileNotFoundException | PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }

        if (!haveRoute || external) {
            for (String network : externalNetworks) {
                String[] parts = network.split("/");
                builder.addRoute(parts[0], Integer.parseInt(parts[1]));
            }
        }

        Intent intent = new Intent(this, this.getClass());
        intent.putExtra("TEARDOWN", true);

        builder.setConfigureIntent(PendingIntent.getService(this, 0x1001, intent, PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));

        /*
        // boolean isTetheringOK = enableTunTethering();
        */

        // this.setUnderlyingNetworks(null);

        while (!mQuited) {
            String linkServer = null;
            String linkDomain = mLinkDomain;

            if (linkDomain != null) {
                Log.d(LOG_TAG, "resolver " + linkDomain);

                try {
                    String domain = linkDomain;
                    String portString = "";
                    InetAddress server = null;

                    if (domain.matches("[^:]*:[0-9][0-9]*$")) {
                        portString = domain.substring(domain.lastIndexOf(':'));
                        domain = domain.replaceFirst(":[0-9][0-9]*$", "");
                        server = getAllByName(domain);
                    } else if (domain.matches("\\[.*\\]:[0-9][0-9]*$")) {
                        portString = domain.substring(domain.lastIndexOf(':'));
                        domain = domain.replaceFirst(":[0-9][0-9]*$", "");
                        server = getAllByName(domain);
                    } else {
                        server = getAllByName(domain);
                    }

                    if (server instanceof Inet4Address) {
                        linkServer = linkDomain.replaceFirst("[^:]*", server.getHostAddress());
                    } else if (server instanceof Inet6Address) {
                        linkServer = "[" + server.getHostAddress() + "]" + portString;
                    }

                    Log.d(LOG_TAG, "get resolv " + linkServer);
                } catch (UnknownHostException e) {
                    Log.d(LOG_TAG, "get resolv " + e.getMessage());
                    e.printStackTrace();
                }

                synchronized (this) {
                    if (!linkDomain.equals(mLinkDomain)) {
                        continue;
                    }

                    if (linkServer != null) {
                        mLinkServer = linkServer;
                        mLinkDomain = null;
                    }
                }
            }

            synchronized (this) {
                if (mNeedEstablish) {
                    ParcelFileDescriptor fileDescriptor = builder.establish();
                    // mNeedEstablish = false;
                    return fileDescriptor;
                }

                if (mQuited) {
                    break;
                }

                try {
                    Log.d(LOG_TAG, "enter wait");
                    wait();
                    Log.d(LOG_TAG, "leave wait");
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }
        }

        return null;
    }

    private boolean isLinkAvailable()
    {
        NetworkInfo info = mManager.getActiveNetworkInfo();

        if (info == null || !info.isConnected()) {
            return false;
        }

        return info.getType() == ConnectivityManager.TYPE_WIFI
                || info.getType() == ConnectivityManager.TYPE_MOBILE
                || info.getType() == ConnectivityManager.TYPE_ETHERNET
                || info.getType() == ConnectivityManager.TYPE_BLUETOOTH;
    }

    private void forward(int tunfd, int linkid) {
        int index = 0;
        int[] pendingFDs = new int[100];

        main_loop:
        while (NotBeVPN.vpn_loop_main(linkid, tunfd) > 0) {
            while (true) {
                synchronized (this) {
                    if (mQuited || mNeedTeardown) {
                        break main_loop;
                    }

                    if (isLinkAvailable()) {
                        Log.d(LOG_TAG, "data ready");
                        break;
                    }

                    try {
                        Log.d(LOG_TAG, "prepare wait enter");
                        this.wait();
                        Log.d(LOG_TAG, "leave wait state");
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                }
            }

            int count = NotBeVPN.vpn_get_pendingfds(linkid, pendingFDs);

            for (int i = 0; i < count; i++) {
                Log.d(LOG_TAG, "protect " + i + " fd " + pendingFDs[i]);
                if (!protect(pendingFDs[i])) {
                    Log.d(LOG_TAG, "protect failure");
                    break main_loop;
                }
            }
        }

        mNeedTeardown = false;
        return;
    }


    public void run() {

        mIsRunning = true;
        while (!mQuited) {
            ParcelFileDescriptor tun = establish();
            if (tun == null) {
                continue;
            }

            int linkid = NotBeVPN.vpn_alloc(mLinkType);
            Log.d(LOG_TAG, "alloc vpn " + linkid + " tunfd " + tun.getFd());
            if (linkid >= 0) {
                mLinkId = linkid;
                NotBeVPN.vpn_set_server(linkid,  mLinkServer);
                forward(tun.getFd(), linkid);
                mLinkId = -1;
            }

            Log.d(LOG_TAG, "close vpn");
            try {
                tun.close();
            } catch (IOException e) {
                e.printStackTrace();
            }

            NotBeVPN.vpn_free(linkid);
        }

        mIsRunning = false;
    }

    public int getRecoveryAction() {
        int action = Settings.System.getInt(this.getContentResolver(),
                "radio.data.stall.recovery.action", 0);
        Log.d(LOG_TAG, "getRecoveryAction: " + action);
        return action;
    }

    private Runnable mDataStallAvoid = new Runnable() {
        private void httpTryNativeConnect(String server) throws IOException {
            SocketChannel socketChannel = SocketChannel.open();
            // socketChannel.configureBlocking(false);
            if (!protect(socketChannel.socket())) throw new IOException("protect data stall tcp socket failure");
            socketChannel.connect(new InetSocketAddress(server, 22));
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
            socketChannel.close();
        }

        @Override
        public void run() {
            while (!mQuited) {
                synchronized (mDataStallThread) {
                    if (!mDataStallTigger) {
                        try {
                            mDataStallThread.wait();
                            /* delay some time before handle. */
                            if (!mQuited) {
                                mDataStallThread.wait(mIsScreenOn? 1000: 5000);
                                Thread.sleep(200);
                            }
                        } catch (InterruptedException e) {
                            Log.d(LOG_TAG, "data stall wait " + e.getMessage());
                        }
                    }

                    if (!mDataStallTigger) {
                        Log.d(LOG_TAG, "data stall is ok, no stall");
                        continue;
                    }

                    mDataStallTigger = false;
                    if (mLinkId == -1 && mNeedEstablish == false) {
                        Log.d(LOG_TAG, "data stall vpn not connected");
                        continue;
                    }
                }

                if (getRecoveryAction() == 0) {
                    Log.d(LOG_TAG, "data stall not needed");
                    continue;
                }

                NetworkInfo info = mManager.getActiveNetworkInfo();
                if (info == null || !info.isConnected()
                        || info.getType() != ConnectivityManager.TYPE_MOBILE) {
                    Log.d(LOG_TAG, "data stall mobile data not connected");
                    continue;
                }

                try {
                    Log.d(LOG_TAG, "data stall do avoid");
                    httpTryNativeConnect(mPingServer);
                    mHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(NotBeService.this, "NotbeVPN data stall ", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    });
                    // httpTryNativeConnect(mLinkServer);
                } catch (IllegalArgumentException e) {
                    Log.d(LOG_TAG, "doDataStallAvoid failure IllegalArgumentException ");
                    e.printStackTrace();
                } catch (IOException e) {
                    Log.d(LOG_TAG, "doDataStallAvoid failure ");
                    e.printStackTrace();
                }
            }

            return;
        }
    };
}
