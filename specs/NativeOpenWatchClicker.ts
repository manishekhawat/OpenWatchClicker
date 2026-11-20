import type { TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';

/**
 * Bridge to the native Android code that makes the phone act as a
 * Bluetooth keyboard and listens for gestures sent by the watch.
 * Methods returning `string` return JSON.
 */
export interface Spec extends TurboModule {
  /** Starts the background service (Bluetooth keyboard + watch listener). */
  startService(): void;
  stopService(): void;
  /** JSON array of {name, address} for devices paired with this phone. */
  getBondedDevices(): string;
  /** Connects to a paired laptop/PC as its keyboard. */
  connectHost(address: string): void;
  disconnectHost(): void;
  /** Asks Android to make the phone visible to nearby devices for 2 minutes. */
  makeDiscoverable(): void;
  /** 'next' or 'prev' — sends Right / Left arrow to the laptop. */
  sendKey(direction: string): void;
  /** JSON status snapshot, see ClickerStatus in App.tsx. */
  getStatus(): string;
}

export default TurboModuleRegistry.getEnforcing<Spec>('NativeOpenWatchClicker');
