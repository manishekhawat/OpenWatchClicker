import React, { useCallback, useEffect, useState } from 'react';
import {
  Permission,
  PermissionsAndroid,
  Platform,
  Pressable,
  ScrollView,
  StatusBar,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import Clicker from './specs/NativeOpenWatchClicker';

type ClickerStatus = {
  serviceRunning: boolean;
  keyboardRegistered: boolean;
  hostName: string | null;
  hostAddress: string | null;
  watchName: string | null;
  lastCommand: 'next' | 'prev' | null;
  lastCommandAt: number;
  lastCommandSource: 'watch' | 'phone' | null;
  error: string | null;
};

type Device = { name: string; address: string };

const EMPTY: ClickerStatus = {
  serviceRunning: false,
  keyboardRegistered: false,
  hostName: null,
  hostAddress: null,
  watchName: null,
  lastCommand: null,
  lastCommandAt: 0,
  lastCommandSource: null,
  error: null,
};

async function requestPermissions(): Promise<boolean> {
  if (Platform.OS !== 'android' || Platform.Version < 31) {
    return true;
  }
  const wanted: Permission[] = [
    PermissionsAndroid.PERMISSIONS.BLUETOOTH_CONNECT,
    PermissionsAndroid.PERMISSIONS.BLUETOOTH_ADVERTISE,
  ];
  if (Platform.Version >= 33) {
    wanted.push(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
  }
  const result = await PermissionsAndroid.requestMultiple(wanted);
  return (
    result[PermissionsAndroid.PERMISSIONS.BLUETOOTH_CONNECT] ===
    PermissionsAndroid.RESULTS.GRANTED
  );
}

function Button({
  title,
  onPress,
  kind = 'primary',
  disabled,
}: {
  title: string;
  onPress: () => void;
  kind?: 'primary' | 'secondary' | 'danger';
  disabled?: boolean;
}) {
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled}
      style={({ pressed }) => [
        styles.button,
        styles[kind],
        (pressed || disabled) && styles.dimmed,
      ]}
    >
      <Text style={[styles.buttonText, kind === 'secondary' && styles.dark]}>
        {title}
      </Text>
    </Pressable>
  );
}

function Row({
  label,
  value,
  ok,
}: {
  label: string;
  value: string;
  ok: boolean;
}) {
  return (
    <View style={styles.row}>
      <View style={[styles.dot, ok ? styles.dotOn : styles.dotOff]} />
      <Text style={styles.rowLabel}>{label}</Text>
      <Text style={styles.rowValue} numberOfLines={1}>
        {value}
      </Text>
    </View>
  );
}

function Main() {
  const [status, setStatus] = useState<ClickerStatus>(EMPTY);
  const [devices, setDevices] = useState<Device[]>([]);

  // Poll native status twice a second — simple and robust.
  useEffect(() => {
    const tick = () => {
      try {
        setStatus(JSON.parse(Clicker.getStatus()));
      } catch {
        // ignore malformed snapshot
      }
    };
    tick();
    const id = setInterval(tick, 500);
    return () => clearInterval(id);
  }, []);

  const refreshDevices = useCallback(() => {
    try {
      setDevices(JSON.parse(Clicker.getBondedDevices()));
    } catch {
      setDevices([]);
    }
  }, []);

  const start = async () => {
    if (await requestPermissions()) {
      Clicker.startService();
      setTimeout(refreshDevices, 500);
    }
  };

  useEffect(() => {
    if (status.serviceRunning && devices.length === 0) {
      refreshDevices();
    }
  }, [status.serviceRunning, devices.length, refreshDevices]);

  const secondsAgo = status.lastCommandAt
    ? Math.round((Date.now() - status.lastCommandAt) / 1000)
    : null;

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <Text style={styles.title}>OpenWatchClicker</Text>
      <Text style={styles.subtitle}>
        Flick your wrist to change slides on your laptop.
      </Text>

      <View style={styles.card}>
        <Row
          label="Service"
          value={status.serviceRunning ? 'Running' : 'Stopped'}
          ok={status.serviceRunning}
        />
        <Row
          label="Keyboard mode"
          value={status.keyboardRegistered ? 'Ready' : 'Not ready'}
          ok={status.keyboardRegistered}
        />
        <Row
          label="Laptop"
          value={status.hostName ?? 'Not connected'}
          ok={!!status.hostName}
        />
        <Row
          label="Watch"
          value={status.watchName ?? 'Not found'}
          ok={!!status.watchName}
        />
        {status.lastCommand && (
          <Text style={styles.last}>
            Last: {status.lastCommand === 'next' ? 'Next ▶' : '◀ Previous'} from{' '}
            {status.lastCommandSource} · {secondsAgo}s ago
          </Text>
        )}
        {status.error && <Text style={styles.error}>{status.error}</Text>}
      </View>

      {!status.serviceRunning ? (
        <Button title="Start" onPress={start} />
      ) : (
        <>
          <Text style={styles.section}>Connect to your laptop</Text>
          <Text style={styles.help}>
            First time: tap “Make phone visible”, then on the laptop open
            Bluetooth settings → Add device → pick this phone. After that,
            choose the laptop below.
          </Text>
          <Button
            title="Make phone visible (2 min)"
            kind="secondary"
            onPress={() => Clicker.makeDiscoverable()}
          />
          {devices.map(d => {
            const connected = d.address === status.hostAddress;
            return (
              <Pressable
                key={d.address}
                style={[styles.device, connected && styles.deviceOn]}
                onPress={() =>
                  connected
                    ? Clicker.disconnectHost()
                    : Clicker.connectHost(d.address)
                }
              >
                <Text style={styles.deviceName}>{d.name}</Text>
                <Text style={styles.deviceAction}>
                  {connected
                    ? 'Connected · tap to disconnect'
                    : 'Tap to connect'}
                </Text>
              </Pressable>
            );
          })}
          <Button
            title="Refresh paired devices"
            kind="secondary"
            onPress={refreshDevices}
          />

          <Text style={styles.section}>Test</Text>
          <View style={styles.testRow}>
            <View style={styles.flex}>
              <Button title="◀ Prev" onPress={() => Clicker.sendKey('prev')} />
            </View>
            <View style={styles.gap} />
            <View style={styles.flex}>
              <Button title="Next ▶" onPress={() => Clicker.sendKey('next')} />
            </View>
          </View>

          <Button
            title="Stop"
            kind="danger"
            onPress={() => Clicker.stopService()}
          />
        </>
      )}
    </ScrollView>
  );
}

export default function App() {
  return (
    <SafeAreaProvider>
      <StatusBar barStyle="dark-content" />
      <SafeAreaView style={styles.safe}>
        <Main />
      </SafeAreaView>
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: '#f5f6f8' },
  container: { padding: 20, paddingBottom: 48 },
  title: { fontSize: 28, fontWeight: '700', color: '#111' },
  subtitle: { fontSize: 15, color: '#555', marginTop: 4, marginBottom: 20 },
  card: {
    backgroundColor: '#fff',
    borderRadius: 14,
    padding: 16,
    marginBottom: 16,
  },
  row: { flexDirection: 'row', alignItems: 'center', paddingVertical: 6 },
  dot: { width: 10, height: 10, borderRadius: 5, marginRight: 10 },
  dotOn: { backgroundColor: '#1a9e5c' },
  dotOff: { backgroundColor: '#c9ccd1' },
  rowLabel: { fontSize: 15, color: '#333', flex: 1 },
  rowValue: { fontSize: 15, color: '#111', fontWeight: '600', maxWidth: '55%' },
  last: { marginTop: 10, color: '#333' },
  error: { marginTop: 10, color: '#b42318' },
  section: {
    fontSize: 17,
    fontWeight: '700',
    marginTop: 12,
    marginBottom: 6,
    color: '#111',
  },
  help: { fontSize: 14, color: '#555', marginBottom: 10, lineHeight: 20 },
  button: {
    borderRadius: 12,
    paddingVertical: 14,
    alignItems: 'center',
    marginVertical: 6,
  },
  primary: { backgroundColor: '#2f5bea' },
  secondary: { backgroundColor: '#e4e7ec' },
  danger: { backgroundColor: '#b42318', marginTop: 24 },
  dimmed: { opacity: 0.6 },
  buttonText: { color: '#fff', fontSize: 16, fontWeight: '600' },
  dark: { color: '#111' },
  device: {
    backgroundColor: '#fff',
    borderRadius: 12,
    padding: 14,
    marginVertical: 4,
    borderWidth: 2,
    borderColor: 'transparent',
  },
  deviceOn: { borderColor: '#1a9e5c' },
  deviceName: { fontSize: 16, fontWeight: '600', color: '#111' },
  deviceAction: { fontSize: 13, color: '#666', marginTop: 2 },
  testRow: { flexDirection: 'row' },
  flex: { flex: 1 },
  gap: { width: 12 },
});
