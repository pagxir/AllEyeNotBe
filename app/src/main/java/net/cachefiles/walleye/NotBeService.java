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
import java.io.File;
import java.io.InputStream;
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
        public String nameServer() {
            return System.getProperty("DNS_SHELL");
        }

        @Override
        public void setIpv6(boolean enabled) {
            routingIpv6 = enabled;
        }

        @Override
        public void setIpv4(boolean enabled) {
            routingIpv4 = enabled;
        }

        @Override
        public void addRoute(String network, int prefix) {

        }

        @Override
        public void resetRoute(int nat64) {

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
    private volatile boolean routingIpv6 = false;
    private volatile boolean routingIpv4 = false;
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

    protected static final String INTENT_DATA_STALL_ALARM =
        "com.android.internal.telephony.data-stall";

    private BroadcastReceiver mWalleyeMonitor = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();

            if (action.equals(Intent.ACTION_SCREEN_OFF)) {
                Log.d(LOG_TAG, "Screen Off");
                mIsScreenOn = false;
                NotBeVPN.vpn_set_powersave(-1, true);
            } else if (action.equals(Intent.ACTION_SCREEN_ON)) {
                Log.d(LOG_TAG, "Screen On");
                mIsScreenOn = true;
                NotBeVPN.vpn_set_powersave(-1, false);
                synchronized (NotBeService.this) {
                    NotBeVPN.vpn_set_lostlink(mLinkId);
                    NotBeService.this.notify();
                }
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
        Map<String, Network> networkMap = new HashMap<>();

        @Override
        public void onAvailable(Network network) {
            super.onAvailable(network);
            String netId = network.toString();
            Log.d(LOG_TAG, "NetworkStateCallback.onAvailable " + netId);

            networkMap.put(netId, network);
            synchronized(NotBeService.this) {
                NotBeVPN.vpn_set_lostlink(mLinkId);
                NotBeService.this.notify();
            }
        }

        private void updateUnderlyingNetwork() {
            int priority = -1;
            Network underlyingNetwork = null;

            for (Map.Entry<String, Network> entry : networkMap.entrySet()) {
                Log.d(LOG_TAG, "key: " + entry.getKey() + " value: " + entry.getValue());

                Network network = entry.getValue();
                NetworkCapabilities capabilities = mManager.getNetworkCapabilities(network);

                if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_FOREGROUND)) {
                    continue;
                }

                int preference = mManager.getMultipathPreference(network);
                if (preference > priority) {
                    underlyingNetwork = network;
                    priority = preference;
                }
            }

            if (null != underlyingNetwork) {
                LinkProperties linkProperties = mManager.getLinkProperties(underlyingNetwork);

                if (linkProperties != null) {
                    List<InetAddress> servers = linkProperties.getDnsServers();
                    if (servers != null) {
                        String hostAddress = null;

                        for (InetAddress server: servers) {
                            if (server instanceof Inet4Address) {
                                hostAddress = server.getHostAddress();
                            }
                        }

                        if (hostAddress != null && !routingIpv4) {
                            String old = System.getProperty("DNS_SHELL");
                            System.setProperty("DNS_SHELL", hostAddress);
                            synchronized(NotBeService.this) {
                                NotBeVPN.vpn_set_dns_shell(hostAddress);
                            }
                        }
                    }
                }
            }

            if (underlyingNetwork != mUnderlyingNetwork) {
                saveUnderlyingNetworks(underlyingNetwork);

                synchronized(NotBeService.this) {
                    NotBeVPN.vpn_set_lostlink(mLinkId);
                    NotBeService.this.notify();
                }
            }
        }

        @Override
        public void onLost(Network network) {
            super.onLost(network);
            String netId = network.toString();
            Log.d(LOG_TAG, "NetworkStateCallback.onLost " + netId);

            networkMap.remove(netId);
            updateUnderlyingNetwork();
        }

        @Override
        public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
            super.onCapabilitiesChanged(network, capabilities);
            String netId = network.toString();
            Log.d(LOG_TAG, "NetworkStateCallback.onCapabilitiesChanged " + netId);

            updateUnderlyingNetwork();
        }
    };

    @Override
    public void onCreate( ) {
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
            // blackPackages = builder.toString();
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

    static InetAddress getAllByName(String domain) throws UnknownHostException {
        InetAddress[] list = InetAddress.getAllByName(domain);

        for (InetAddress item: list) {
            if (item instanceof Inet4Address) {
                return item;
			} else if (item instanceof Inet6Address) {
                Inet6Address address = (Inet6Address)item;
                byte[] target = address.getAddress();
                int match = (target[0] & 0x20);
                if (match != 0x20) continue;
                return item;
            }
        }

        return null;
    }

    static String convertStreamToString(InputStream is) {
        java.util.Scanner s = new java.util.Scanner(is).useDelimiter("\\A");
        return s.hasNext() ? s.next() : "";
    }


    Builder setupBuilder() {
        Builder builder = new Builder().setBlocking(false);
        boolean haveNS = false, haveIP = false, haveSession = true;

        try {
            File tempFile = new File("netif.conf");

            InputStream fsin = tempFile.exists()? this.openFileInput("netif.conf"): getResources().openRawResource(R.raw.ifconfig);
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
                    if (args.length > 1) { mPingServer = args[1]; Log.d(LOG_TAG, "setPingServer " + args[1]); }
                } else if (strip.startsWith("allowFamily")) {
                    if (args.length > 1 && (args[1] == "inet")) { builder.allowFamily(AF_INET); Log.d(LOG_TAG, "allowFamily AF_INET"); }
                    if (args.length > 1 && (args[1] == "inet6")) { builder.allowFamily(AF_INET6); Log.d(LOG_TAG, "allowFamily AF_INET6"); }
                } else if (strip.startsWith("allowBypass")) {
                    builder.allowBypass();
		    Log.d(LOG_TAG, "allowBypass");
                } else if (strip.startsWith("excludeRoute")) {
                    if (args.length > 1) {
                        Log.d("excludeRoute", "prefix = " + args[1]);
                        String[] route_item = args[1].replaceAll("[^0-9a-fA-f:./]", "").split("/");
                        if (route_item.length > 1) {
                            // builder.excludeRoute(new android.net.IpPrefix(InetAddress.getByName(ipv6Address), 4));
                            Log.d(LOG_TAG, "excludeRoute " + route_item[0] + "/" + Integer.parseInt(route_item[1]));
                            // haveRoute = true;
                        }
                    }
                } else if (strip.startsWith("runCmdShell")) {
                    if (args.length > 1) {
                        NotBeVPN.vpn_run_cmd_shell(strip.replaceFirst("runCmdShell", ""));
                        Log.d(LOG_TAG, strip);
                    }
                } else if (strip.startsWith("setDnsShell")) {
                    String dnsServer = null;
                    if (args.length > 1) { dnsServer = args[1];  }
                    else {
                        ConnectivityManager manager = mManager;
                        Network network = manager.getActiveNetwork();
                        if (network != null) {
                            LinkProperties linkProperties = manager.getLinkProperties(network);
                            if (linkProperties == null) {
                                continue;
                            }

                            synchronized(this) {
                                try {
                                    wait(17);
                                } catch (InterruptedException e) {
                                    Log.d(LOG_TAG, "InterruptedException");
                                }
                            }

                            linkProperties = manager.getLinkProperties(network);
                            if (linkProperties == null) {
                                continue;
                            }

                            Log.d("DnsInfo", "dns = " + linkProperties.getDnsServers());
                            Log.d("DnsInfo", "iface = " + linkProperties.getInterfaceName());
                            List<InetAddress> servers = linkProperties.getDnsServers();
                            if (servers != null) {
                                String hostAddress = null;

                                for (InetAddress server: servers) {
                                    if (server instanceof Inet4Address) {
                                        hostAddress = server.getHostAddress();
                                    }
                                }

                                if (hostAddress != null) {
                                    String old = System.getProperty("DNS_SHELL");
                                    System.setProperty("DNS_SHELL", hostAddress);
                                    dnsServer = hostAddress;
                                }
                            }
                        }
                    }

                    synchronized(this) {
                        if (dnsServer != null && !routingIpv4) {
                            Log.d(LOG_TAG, "setDnsShell " + dnsServer);
                            NotBeVPN.vpn_set_dns_shell(dnsServer);
                        } else {
                            NotBeVPN.vpn_set_dns_shell("none");
			}
                    }
                } else if (strip.startsWith("addDnsServer")) {
                    if (args.length > 1 &&
                            !(routingIpv4 && !routingIpv6 && args[1].contains(":"))) {
                        builder.addDnsServer(args[1]);
                        Log.d(LOG_TAG, "addDnsServer " + args[1]);
                        haveNS = true;
                    }
                } else if (strip.startsWith("addAddress")) {
                    if (args.length > 1 &&
                            !(routingIpv4 && !routingIpv6 && args[1].contains(":"))) {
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

        if (!haveIP || routingIpv4) {
            builder.addAddress("10.2.0.1", 26);
            Log.d(LOG_TAG, "addAddress 10.2.0.2/26");
            builder.addRoute("10.2.0.0", 26);
            Log.d(LOG_TAG, "addRoute 10.2.0.0/26");
        }

        if (!haveNS || routingIpv4) {
            builder.addDnsServer("8.8.8.8");
            Log.d(LOG_TAG, "addDnsServer 8.8.8.8");

            for (String prefix: Constants.ipv4Routes) {
                Constants.NetPrefix netPrefix = Constants.parseRoute(prefix);
                builder.addRoute(netPrefix.network, netPrefix.prefixLength);
            }
        }

        if (!haveSession) {
            builder.setSession("LastVPN: " + (mLinkDomain == null ? mLinkServer : mLinkDomain));
            Log.d(LOG_TAG, "setSession LastVPN: " + (mLinkDomain == null ? mLinkServer : mLinkDomain));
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
                    if (route_item.length > 1 &&
                            !(routingIpv4 && !routingIpv6 && route_item[1].contains(":"))) {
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
/* 
            String[] profiles = getPrefs("prefs.conf", R.raw.prefs);
*/
            InputStream inputStream = getResources().openRawResource(routingIpv6? R.raw.route_ipv6: R.raw.route);
            if (inputStream != null) {
                String externalNetworks = convertStreamToString(inputStream);
                for (String network : externalNetworks.split("\n")) {
                    String[] parts = network.split("/");
                    if (parts.length >= 2 && !parts[0].contains("#") &&
                            !(routingIpv4 && !routingIpv6 && parts[1].contains(":"))) {
                        builder.addRoute(parts[0], Integer.parseInt(parts[1]));
                        Log.d(LOG_TAG, "addRoute " + parts[0] + "/" + Integer.parseInt(parts[1]));
		    }
                }
            }
        }

	builder.setMetered(false);

        return builder;
    }

    private ParcelFileDescriptor establish() {
        Intent intent = new Intent(this, this.getClass());
        intent.putExtra("TEARDOWN", true);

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
                   Builder builder = setupBuilder();
		   builder.setConfigureIntent(PendingIntent.getService(this, 0x1001, intent, PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));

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

    private Network mUnderlyingNetwork = null;
    public void saveUnderlyingNetworks(Network network) {
        mUnderlyingNetwork = network;
    }

    private boolean isLinkAvailable() {
        if (mUnderlyingNetwork == null) {
            return false;
        }

        NetworkCapabilities capabilities = mManager.getNetworkCapabilities(mUnderlyingNetwork);
        return capabilities != null && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_FOREGROUND);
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

                if (mUnderlyingNetwork == null ||
                        mManager.getNetworkCapabilities(mUnderlyingNetwork) == null ||
                        !mManager.getNetworkCapabilities(mUnderlyingNetwork).hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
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
