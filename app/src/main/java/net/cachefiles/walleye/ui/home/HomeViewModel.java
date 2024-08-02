package net.cachefiles.walleye.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class HomeViewModel extends ViewModel {
    private final MutableLiveData<Boolean> mState;

    public HomeViewModel() {
        mState = new MutableLiveData<>();
        mState.setValue(false);
    }

    public LiveData<Boolean> getState() {
        return mState;
    }

    public void setState(boolean state) {
        mState.setValue(state);
    }
}
