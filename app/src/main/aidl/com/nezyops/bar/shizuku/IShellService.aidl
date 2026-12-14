package com.nezyops.bar.shizuku;

// Minimal Shizuku user-service used only for whitelisted `settings` commands
// (see StockStatusBarController). Bump the UserServiceArgs version in
// ShizukuShellExecutor whenever this interface changes.
interface IShellService {
    String exec(String command);
    void destroy();
}
