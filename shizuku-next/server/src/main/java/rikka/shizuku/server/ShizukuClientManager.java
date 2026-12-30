package rikka.shizuku.server;

public class ShizukuClientManager extends ClientManager<ShizukuConfigManager> {

    public ShizukuClientManager(ShizukuConfigManager configManager) {
        super(configManager);
    }

    @Override
    protected boolean isInitiallyAllowed(int uid, String packageName) {
        ShizukuConfig.PackageEntry entry = getConfigManager().find(uid);
        return entry != null && entry.isAllowed() && entry.packages != null && entry.packages.contains(packageName);
    }
}
