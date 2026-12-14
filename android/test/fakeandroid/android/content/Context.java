package android.content;

import android.content.res.AssetManager;

public abstract class Context {
	public Context getApplicationContext() {
		return this;
	}

	public Context createDeviceProtectedStorageContext() {
		return this;
	}

	public AssetManager getAssets() {
		return new AssetManager();
	}
}
