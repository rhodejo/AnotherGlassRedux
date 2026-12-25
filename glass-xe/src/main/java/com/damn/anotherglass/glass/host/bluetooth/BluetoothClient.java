package com.damn.anotherglass.glass.host.bluetooth;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.damn.anotherglass.shared.Constants;
import com.damn.anotherglass.shared.rpc.IRPCClient;
import com.damn.anotherglass.shared.rpc.IMessageSerializer;
import com.damn.anotherglass.shared.rpc.RPCHandler;
import com.damn.anotherglass.shared.rpc.RPCMessage;
import com.damn.anotherglass.shared.rpc.RPCMessageListener;
import com.damn.anotherglass.shared.rpc.SerializerProvider;
import com.damn.anotherglass.shared.utility.Closeables;
import com.damn.anotherglass.shared.utility.DisconnectReceiver;
import com.damn.anotherglass.shared.utility.Sleep;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicBoolean;

public class BluetoothClient implements IRPCClient {

    private static final String TAG = "BluetoothClient";

    private static final long SHUTDOWN_TIMEOUT_MS = 1000;

    // the phone listens again once it notices that the previous connection is gone, up to 20 s
    private static final int CONNECT_ATTEMPTS = 20; // about 30 s
    private static final long CONNECT_RETRY_MS = 1500;
    private static final long ENABLE_TIMEOUT_MS = 15_000;

    private volatile Connection mConnection; // should be atomic

    private class Connection extends Thread {

        private final Context mContext;

        private final BlockingQueue<RPCMessage> mQueue = new LinkedBlockingDeque<>();

        private final RPCHandler mHandler;

        private volatile BluetoothSocket mSocket;

        private volatile boolean mConnected = false; // are we are actually connected

        public Connection(Context context, RPCMessageListener listener) {
            mContext = context;
            mHandler = new RPCHandler(listener);
        }

        @SuppressLint("MissingPermission")
        @Override
        public void run() {
            try {
//                if (ActivityCompat.checkSelfPermission(mContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
//                    Log.e(TAG, "Missing permission, aborting the connection");
//                    return;
//                }
                BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                enable(bt);
                bt.cancelDiscovery();
                Set<BluetoothDevice> pairedDevices = bt.getBondedDevices();
                if (null == pairedDevices || pairedDevices.isEmpty()) {
                    Log.e(TAG, "No paired devices found, aborting the connection");
                    return;
                }
                for (BluetoothDevice device : pairedDevices) {
                    // connect to the first phone we find
                    if (BluetoothClass.Device.PHONE_SMART == device.getBluetoothClass().getDeviceClass()) {
                        runLoop(device);
                        break;
                    }
                }
            } catch (IOException e) {
                Log.w(TAG, "Connection lost: " + e.getMessage());
            } catch (Exception e) {
                Log.e(TAG, "Connection exception", e);
            } finally {
                Log.i(TAG, "Client has stopped");
                mConnected = false;
                mConnection = null;
                mHandler.onConnectionLost("Connection was shut down");
            }
        }

        /** There are no paired devices while Bluetooth is off. */
        @SuppressLint("MissingPermission")
        private void enable(@NonNull BluetoothAdapter bt) {
            if (bt.isEnabled())
                return;
            Log.w(TAG, "Bluetooth is off, turning it on");
            mHandler.onWaiting();
            bt.enable();
            for (int i = 0; i < ENABLE_TIMEOUT_MS / 100 && !bt.isEnabled() && mConnection == this; i++)
                Sleep.sleep(100);
        }

        public void send(@NonNull RPCMessage message) {
            if(!mQueue.offer(message))
                Log.e(TAG, "Failed to queue message");
        }

        public void shutdown() {
            Log.i(TAG, "Connection shutdown requested");
            // send empty message to notify host we are shutting down
            mQueue.add(new RPCMessage(null, null));
            try {
                join(SHUTDOWN_TIMEOUT_MS);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
            if (isAlive()) // still connecting
                Closeables.close(mSocket);
            Log.i(TAG, "Connection was shut down");
        }

        /**
         * Only ever connects to our own service on the phone. Do not guess the channel instead:
         * other ones belong to the phone, such as the headset profile, which this would break.
         */
        @SuppressLint("MissingPermission")
        private BluetoothSocket connect(@NonNull BluetoothDevice device) throws IOException {
            for (int attempt = 1; ; attempt++) {
                BluetoothSocket socket = device.createInsecureRfcommSocketToServiceRecord(Constants.uuid);
                mSocket = socket;
                try {
                    socket.connect();
                    return socket;
                } catch (IOException e) {
                    Closeables.close(socket);
                    Log.w(TAG, "Connection attempt " + attempt + " failed: " + e.getMessage());
                    if (attempt >= CONNECT_ATTEMPTS || mConnection != this)
                        throw e;
                }
                if (attempt == 1)
                    mHandler.onWaiting();
                Sleep.sleep(CONNECT_RETRY_MS);
                if (mConnection != this)
                    throw new IOException("Stopped while connecting");
            }
        }

        @SuppressLint("MissingPermission")
        private void runLoop(@NonNull BluetoothDevice device) throws Exception {
            BluetoothSocket socket = null;
            try {
                socket = connect(device);
                Log.i(TAG, "Client has connected to " + device.getName());
                AtomicBoolean active = new AtomicBoolean(true);
                try (DisconnectReceiver ignored = new DisconnectReceiver(mContext, device, () -> active.getAndSet(false));
                     OutputStream outputStream = socket.getOutputStream();
                     InputStream inputStream = socket.getInputStream()) {
                    IMessageSerializer serializer = SerializerProvider.getSerializer(inputStream, outputStream);
                    mConnected = true;
                    mHandler.onConnectionStarted(device.getName());
                    while (active.get()) {
                        while (null != mQueue.peek()) {
                            RPCMessage message = mQueue.take();
                            serializer.writeMessage(message);
                            Log.v(TAG, "Message " + message.service + "/" + message.type + " was sent");
                            if (null == message.service) {
                                Log.d(TAG, "Shutdown requested");
                                return;
                            }
                        }
                        while (serializer.isReady() || inputStream.available() > 0) {
                            RPCMessage objectReceived = serializer.readMessage();
                            if (null == objectReceived || null == objectReceived.service) {
                                Log.d(TAG, "Remote shutdown or connection lost");
                                return;
                            }
                            mHandler.onDataReceived(objectReceived);
                            Log.v(TAG, "Message " + objectReceived.service + "/" + objectReceived.type + " was received");
                        }
                        Sleep.sleep(100);
                    }
                }
            } finally {
                if (socket != null)
                    socket.close();
            }
        }

        public boolean isConnected() {
            return mConnected;
        }
    }

    @Override
    public void start(Context context, RPCMessageListener listener) {
        // todo: pass startup errors up
        if (null != mConnection) {
            Log.e(TAG, "Connection is already present");
            return;
        }
        mConnection = new Connection(context, listener);
        mConnection.start();
    }

    @Override
    public void send(@NonNull RPCMessage message) {
        Connection connection = mConnection;
        if (null == connection || !connection.isConnected()) {
            Log.d(TAG, "Connection is not active, message was not sent");
            return;
        }
        connection.send(message);
    }

    @Override
    public void stop() {
        Connection connection = mConnection;
        mConnection = null;
        if (null != connection) {
            connection.shutdown();
        }
    }

}
