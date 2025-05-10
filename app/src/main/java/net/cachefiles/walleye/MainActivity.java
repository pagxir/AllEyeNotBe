package net.cachefiles.walleye;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import net.cachefiles.walleye.databinding.ActivityMainBinding;
import net.cachefiles.walleye.ui.home.HomeViewModel;
import net.cachefiles.walleye.ui.notifications.NotificationsViewModel;
import net.cachefiles.walleye.ui.dashboard.DashboardViewModel;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private boolean routingIpv6 = false;
    private boolean routingIpv4 = false;
    private boolean connectionOkay = false;
    final static String LOG_TAG = "WalleyeUI";
    static String serverURI = "udp://one.cachefiles.net:8080";

    private ServiceConnection mConnection = new ServiceConnection() {
        INotBeAidlInterface mAidl = null;

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(LOG_TAG, "onServiceConnected");
            mAidl = INotBeAidlInterface.Stub.asInterface(iBinder);
            updateView(mAidl);
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.d(LOG_TAG, "onServiceDisconnected");
            connectionOkay = false;
            mAidl = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        BottomNavigationView navView = findViewById(R.id.nav_view);
        // Passing each menu ID as a set of Ids because each
        // menu should be considered as top level destinations.
        AppBarConfiguration appBarConfiguration = new AppBarConfiguration.Builder(
                R.id.navigation_home, R.id.navigation_dashboard, R.id.navigation_notifications, R.id.navigation_settings)
                .build();
        NavController navController = Navigation.findNavController(this, R.id.nav_host_fragment_activity_main);
        NavigationUI.setupActionBarWithNavController(this, navController, appBarConfiguration);
        NavigationUI.setupWithNavController(binding.navView, navController);

    }

    @Override
    public void onResume() {
        super.onResume();
        Log.d(LOG_TAG, "onResume");

        final Intent intent = new Intent();
        intent.setClassName("net.cachefiles.walleye", "net.cachefiles.walleye.NotBeService");
        intent.putExtra("SERVER", serverURI);
        bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
    }

    @Override
    public void onPause() {
        super.onPause();
        Log.d(LOG_TAG, "onPause");

        connectionOkay = false;
        unbindService(mConnection);
    }

    public void updateView(INotBeAidlInterface aidl) {
        String dnsShell = null;
        HomeViewModel model = new ViewModelProvider(this).get(HomeViewModel.class);

        try {
            model.setState(aidl.connected());
            dnsShell = aidl.nameServer();
            connectionOkay = true;
        } catch (RemoteException e) {
            Log.d(LOG_TAG, "aidl.connected: " + e);
        }

        final Intent intent = new Intent();
        intent.setClassName("net.cachefiles.walleye", "net.cachefiles.walleye.NotBeService");
        intent.putExtra("SERVER", serverURI);

        model.getState().observe(this, uiState -> {
            if (!connectionOkay) {
                return;
            }

            try {
                aidl.setIpv6(routingIpv6);
                aidl.setIpv4(routingIpv4);
            } catch (RemoteException e) {
                Log.d(LOG_TAG, "aidl.connected: " + e);
            }

	    Log.d(LOG_TAG, "aidl. routingIpv4=" + routingIpv4 + " routingIpv6=" + routingIpv6);
            if (uiState) {
                intent.putExtra("ESTABLISH", true);
                intent.removeExtra("TEARDOWN");
            } else {
                intent.removeExtra("ESTABLISH");
                intent.putExtra("TEARDOWN", true);
            }

            intent.putExtra("SERVER", serverURI);
            startService(intent);
        });

        model.getIpv6State().observe(this, uiState -> {
            Log.d(LOG_TAG, "Ipv6State: " + uiState);
            routingIpv6 = uiState;
        });

        model.getIpv4State().observe(this, uiState -> {
            Log.d(LOG_TAG, "Ipv4State: " + uiState);
            routingIpv4 = uiState;
        });

        if (dnsShell != null) {
            NotificationsViewModel model1 = new ViewModelProvider(this).get(NotificationsViewModel.class);
            model1.setText(dnsShell);
        }

        DashboardViewModel dashboardViewModel =
            new ViewModelProvider(this).get(DashboardViewModel.class);

        dashboardViewModel.getText().observe(this, uiState -> {
            Log.d(LOG_TAG, "DashboardViewModel: " + uiState);
            model.setText(uiState);
            serverURI = uiState;
        });
    }
}
