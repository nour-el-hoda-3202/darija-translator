import React, { useEffect, useState } from "react";
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  Modal,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
  useColorScheme,
} from "react-native";
import { StatusBar } from "expo-status-bar";
import { SafeAreaProvider, SafeAreaView } from "react-native-safe-area-context";
import * as Speech from "expo-speech";
import * as Clipboard from "expo-clipboard";
import AsyncStorage from "@react-native-async-storage/async-storage";
import { translate } from "./src/api";

const DEFAULT_SETTINGS = {
  // Android emulator reaches the host machine through 10.0.2.2.
  // On a real phone, use the LAN IP of the computer running the service.
  serverUrl: Platform.OS === "android" ? "http://10.0.2.2:8080" : "http://localhost:8080",
  username: "darija",
  password: "darija2025",
};

const LANGUAGES = [
  { value: "auto", label: "Auto" },
  { value: "English", label: "English" },
  { value: "French", label: "Français" },
  { value: "Spanish", label: "Español" },
];

export default function App() {
  return (
    <SafeAreaProvider>
      <TranslatorScreen />
    </SafeAreaProvider>
  );
}

function TranslatorScreen() {
  const dark = useColorScheme() === "dark";
  const c = dark ? darkColors : lightColors;

  const [settings, setSettings] = useState(DEFAULT_SETTINGS);
  const [showSettings, setShowSettings] = useState(false);
  const [text, setText] = useState("");
  const [sourceLanguage, setSourceLanguage] = useState("auto");
  const [script, setScript] = useState("arabic");
  const [result, setResult] = useState(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [history, setHistory] = useState([]);

  useEffect(() => {
    AsyncStorage.multiGet(["settings", "history"]).then(([[, s], [, h]]) => {
      if (s) setSettings({ ...DEFAULT_SETTINGS, ...JSON.parse(s) });
      if (h) setHistory(JSON.parse(h));
    });
  }, []);

  const saveSettings = async (next) => {
    setSettings(next);
    await AsyncStorage.setItem("settings", JSON.stringify(next));
    setShowSettings(false);
  };

  const onTranslate = async () => {
    if (!text.trim()) return;
    setLoading(true);
    setError("");
    try {
      const data = await translate(settings, { text: text.trim(), sourceLanguage, script });
      setResult(data);
      const next = [{ source: data.sourceText, translation: data.translation }, ...history.filter((h) => h.source !== data.sourceText)].slice(0, 10);
      setHistory(next);
      AsyncStorage.setItem("history", JSON.stringify(next));
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  const speak = () => {
    if (!result) return;
    Speech.stop();
    Speech.speak(result.translation, { language: script === "latin" ? "fr-FR" : "ar", rate: 0.95 });
  };

  return (
    <SafeAreaView style={[styles.flex, { backgroundColor: c.bg }]}>
      <StatusBar style={dark ? "light" : "dark"} />
      <KeyboardAvoidingView style={styles.flex} behavior={Platform.OS === "ios" ? "padding" : undefined}>
        <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
          <View style={styles.header}>
            <Text style={[styles.title, { color: c.text }]}>🇲🇦 Darija Translator</Text>
            <Pressable onPress={() => setShowSettings(true)} hitSlop={10}>
              <Text style={styles.icon}>⚙️</Text>
            </Pressable>
          </View>

          <View style={styles.chips}>
            {LANGUAGES.map((l) => (
              <Chip key={l.value} label={l.label} active={sourceLanguage === l.value} onPress={() => setSourceLanguage(l.value)} c={c} />
            ))}
          </View>

          <TextInput
            style={[styles.input, { backgroundColor: c.surface, color: c.text, borderColor: c.border }]}
            placeholder="Type text to translate…"
            placeholderTextColor={c.muted}
            value={text}
            onChangeText={setText}
            multiline
          />

          <View style={styles.chips}>
            <Chip label="العربية" active={script === "arabic"} onPress={() => setScript("arabic")} c={c} />
            <Chip label="Arabizi" active={script === "latin"} onPress={() => setScript("latin")} c={c} />
          </View>

          <Pressable style={[styles.button, { backgroundColor: c.primary, opacity: loading ? 0.7 : 1 }]} onPress={onTranslate} disabled={loading}>
            {loading ? <ActivityIndicator color="#fff" /> : <Text style={styles.buttonText}>Translate to Darija</Text>}
          </Pressable>

          {!!error && <Text style={[styles.error, { color: c.error }]}>{error}</Text>}

          {result && (
            <View style={[styles.card, { backgroundColor: c.surface, borderColor: c.border }]}>
              <Text selectable style={[styles.translation, { color: c.text, textAlign: script === "arabic" ? "right" : "left" }]}>
                {result.translation}
              </Text>
              <View style={styles.row}>
                <Pressable onPress={speak} hitSlop={8}><Text style={styles.icon}>🔊</Text></Pressable>
                <Pressable onPress={() => Clipboard.setStringAsync(result.translation)} hitSlop={8}><Text style={styles.icon}>📋</Text></Pressable>
                <Text style={[styles.meta, { color: c.muted }]}>{result.model} · {result.durationMs} ms</Text>
              </View>
            </View>
          )}

          {history.length > 0 && (
            <View style={{ marginTop: 18 }}>
              <Text style={[styles.section, { color: c.muted }]}>History</Text>
              {history.map((h, i) => (
                <Pressable key={i} onPress={() => { setText(h.source); setResult({ ...result, translation: h.translation, model: "history", durationMs: 0 }); }}
                  style={[styles.historyItem, { backgroundColor: c.surface, borderColor: c.border }]}>
                  <Text style={{ color: c.muted }} numberOfLines={1}>{h.source}</Text>
                  <Text style={{ color: c.text, fontSize: 16 }}>{h.translation}</Text>
                </Pressable>
              ))}
            </View>
          )}
        </ScrollView>
      </KeyboardAvoidingView>

      <SettingsModal visible={showSettings} initial={settings} onSave={saveSettings} onClose={() => setShowSettings(false)} c={c} />
    </SafeAreaView>
  );
}

function Chip({ label, active, onPress, c }) {
  return (
    <Pressable onPress={onPress}
      style={[styles.chip, { borderColor: active ? c.primary : c.border, backgroundColor: active ? c.primary : c.surface }]}>
      <Text style={{ color: active ? "#fff" : c.text }}>{label}</Text>
    </Pressable>
  );
}

function SettingsModal({ visible, initial, onSave, onClose, c }) {
  const [form, setForm] = useState(initial);
  useEffect(() => setForm(initial), [initial, visible]);
  const field = (key, label, extra = {}) => (
    <View style={{ marginBottom: 12 }}>
      <Text style={{ color: c.muted, marginBottom: 4 }}>{label}</Text>
      <TextInput style={[styles.field, { color: c.text, borderColor: c.border, backgroundColor: c.bg }]}
        value={form[key]} onChangeText={(v) => setForm({ ...form, [key]: v })} autoCapitalize="none" autoCorrect={false} {...extra} />
    </View>
  );
  return (
    <Modal visible={visible} animationType="slide" transparent onRequestClose={onClose}>
      <View style={styles.modalBackdrop}>
        <View style={[styles.modal, { backgroundColor: c.surface }]}>
          <Text style={[styles.title, { color: c.text, marginBottom: 16 }]}>Server settings</Text>
          {field("serverUrl", "Server URL", { keyboardType: "url" })}
          {field("username", "Username")}
          {field("password", "Password", { secureTextEntry: true })}
          <View style={[styles.row, { justifyContent: "flex-end", gap: 12 }]}>
            <Pressable onPress={onClose}><Text style={{ color: c.muted, padding: 10 }}>Cancel</Text></Pressable>
            <Pressable onPress={() => onSave(form)} style={[styles.button, { backgroundColor: c.primary, marginTop: 0, paddingHorizontal: 20 }]}>
              <Text style={styles.buttonText}>Save</Text>
            </Pressable>
          </View>
        </View>
      </View>
    </Modal>
  );
}

const lightColors = { bg: "#f7f5f2", surface: "#ffffff", text: "#1d1d1f", muted: "#6b6b70", border: "#dedad4", primary: "#c1272d", error: "#b42318" };
const darkColors = { bg: "#18181a", surface: "#232326", text: "#f2f2f2", muted: "#a1a1a6", border: "#3a3a3e", primary: "#e0474d", error: "#ff6b5e" };

const styles = StyleSheet.create({
  flex: { flex: 1 },
  container: { padding: 16 },
  header: { flexDirection: "row", justifyContent: "space-between", alignItems: "center", marginBottom: 16 },
  title: { fontSize: 22, fontWeight: "700" },
  icon: { fontSize: 22, marginRight: 12 },
  chips: { flexDirection: "row", flexWrap: "wrap", gap: 8, marginBottom: 12 },
  chip: { borderWidth: 1, borderRadius: 16, paddingHorizontal: 12, paddingVertical: 6 },
  input: { minHeight: 120, borderWidth: 1, borderRadius: 12, padding: 12, fontSize: 16, textAlignVertical: "top", marginBottom: 12 },
  button: { borderRadius: 12, paddingVertical: 14, alignItems: "center", marginTop: 4 },
  buttonText: { color: "#fff", fontWeight: "700", fontSize: 16 },
  error: { marginTop: 12 },
  card: { marginTop: 16, borderWidth: 1, borderRadius: 12, padding: 14 },
  translation: { fontSize: 24, marginBottom: 10 },
  row: { flexDirection: "row", alignItems: "center" },
  meta: { fontSize: 12, marginLeft: "auto" },
  section: { fontSize: 13, marginBottom: 6, textTransform: "uppercase" },
  historyItem: { borderWidth: 1, borderRadius: 10, padding: 10, marginBottom: 6 },
  modalBackdrop: { flex: 1, justifyContent: "flex-end", backgroundColor: "rgba(0,0,0,0.4)" },
  modal: { padding: 20, borderTopLeftRadius: 20, borderTopRightRadius: 20 },
  field: { borderWidth: 1, borderRadius: 8, padding: 10, fontSize: 16 },
});
