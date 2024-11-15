package net.cachefiles.walleye;

import android.content.Context;
import android.os.AsyncTask;
import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import android.widget.Toast;

public class DownloadTask extends AsyncTask<String, Void, String> {

    private Context context;

    public DownloadTask(Context context) {
	this.context = context;
    }

    @Override
    protected String doInBackground(String... urls) {
	String result = "";
	HttpURLConnection urlConnection = null;

	try {
	    // 建立URL连接
	    URL url = new URL(urls[0]);
	    urlConnection = (HttpURLConnection) url.openConnection();
	    urlConnection.setRequestMethod("GET");
	    urlConnection.setConnectTimeout(5000);
	    urlConnection.setReadTimeout(5000);

	    int bytesRead;
	    byte[] buffer = new byte[4096];
	    InputStream inputStream = urlConnection.getInputStream();
	    FileOutputStream outputStream = context.openFileOutput("NotBeConf.txt", Context.MODE_PRIVATE);

	    while ((bytesRead = inputStream.read(buffer)) != -1) {
		outputStream.write(buffer, 0, bytesRead);
	    }

	    outputStream.close();
	    inputStream.close();
	    result = "Success";

	} catch (Exception e) {
	    e.printStackTrace();
	    result = "Error: " + e.getMessage();
	} finally {
	    if (urlConnection != null) {
		urlConnection.disconnect();
	    }
	}
	return result;
    }

    @Override
    protected void onPostExecute(String result) {
	super.onPostExecute(result);
	Toast.makeText(context, result, Toast.LENGTH_SHORT).show();
    }
}
