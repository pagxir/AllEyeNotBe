package net.cachefiles.walleye;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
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

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    final static String LOG_TAG = "WalleyeUI";
    final static String serverURI = "udp://one.cachefiles.net:8080";

    private ServiceConnection mConnection = new ServiceConnection() {
        INotBeAidlInterface mAidl = null;

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(LOG_TAG, "onServiceConnected");
            mAidl = INotBeAidlInterface.Stub.asInterface(iBinder);
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            Log.d(LOG_TAG, "onServiceDisconnected");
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
                R.id.navigation_home, R.id.navigation_dashboard, R.id.navigation_notifications)
                .build();
        NavController navController = Navigation.findNavController(this, R.id.nav_host_fragment_activity_main);
        NavigationUI.setupActionBarWithNavController(this, navController, appBarConfiguration);
        NavigationUI.setupWithNavController(binding.navView, navController);

        final Intent intent = new Intent();
        intent.setClassName("net.cachefiles.walleye", "net.cachefiles.walleye.NotBeService");
        intent.putExtra("SERVER", serverURI);
        bindService(intent, mConnection, Context.BIND_AUTO_CREATE);

        HomeViewModel model = new ViewModelProvider(this).get(HomeViewModel.class);

        model.getState().observe(this, uiState -> {

            if (uiState) {
                intent.putExtra("ESTABLISH", true);
                intent.removeExtra("TEARDOWN");
            } else {
                intent.removeExtra("ESTABLISH");
                intent.putExtra("TEARDOWN", true);
            }

            startService(intent);
        });
    }

}
