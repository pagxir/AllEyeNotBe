package net.cachefiles.walleye.ui.notifications;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class NotificationsViewModel extends ViewModel {

    private final MutableLiveData<String> mText;

    public NotificationsViewModel() {
        mText = new MutableLiveData<>();

        String dnsShell =  System.getProperty("DNS_SHELL");
        if (dnsShell != null)
            mText.setValue(dnsShell);
    }

    public void setText(String title) {
        mText.setValue(title);
    }

    public LiveData<String> getText() {
        return mText;
    }
}
