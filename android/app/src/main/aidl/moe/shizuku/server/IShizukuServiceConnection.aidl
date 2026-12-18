package moe.shizuku.server;

import android.os.IBinder;

interface IShizukuServiceConnection {
    oneway void connected(in IBinder binder) = 1;
    oneway void died() = 2;
}
