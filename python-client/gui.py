"""Small Tkinter desktop app for the Darija Translator service (standard library only).

    python gui.py
"""
from __future__ import annotations

import os
import threading
import tkinter as tk
from tkinter import messagebox, ttk

from darija_client import DarijaTranslatorClient, TranslatorError

LANGUAGES = ["auto", "English", "French", "Spanish", "Modern Standard Arabic"]


class App(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title("Darija Translator")
        self.geometry("620x480")
        self.client = DarijaTranslatorClient(
            os.getenv("TRANSLATOR_URL", "http://localhost:8080"),
            os.getenv("TRANSLATOR_USER", "darija"),
            os.getenv("TRANSLATOR_PASSWORD", "darija2025"),
        )

        pad = {"padx": 10, "pady": 5}
        ttk.Label(self, text="Text to translate:").pack(anchor="w", **pad)
        self.source = tk.Text(self, height=7, wrap="word", font=("Segoe UI", 12))
        self.source.pack(fill="both", expand=True, **pad)

        bar = ttk.Frame(self)
        bar.pack(fill="x", **pad)
        self.lang = ttk.Combobox(bar, values=LANGUAGES, state="readonly", width=24)
        self.lang.set("auto")
        self.lang.pack(side="left")
        self.script = ttk.Combobox(bar, values=["arabic", "latin"], state="readonly", width=10)
        self.script.set("arabic")
        self.script.pack(side="left", padx=8)
        self.button = ttk.Button(bar, text="Translate to Darija", command=self.translate)
        self.button.pack(side="right")

        ttk.Label(self, text="Darija:").pack(anchor="w", **pad)
        self.output = tk.Text(self, height=7, wrap="word", font=("Segoe UI", 15), state="disabled")
        self.output.pack(fill="both", expand=True, **pad)
        self.status = ttk.Label(self, text="", foreground="#6b6b70")
        self.status.pack(anchor="w", **pad)

    def translate(self) -> None:
        text = self.source.get("1.0", "end").strip()
        if not text:
            return
        self.button.config(state="disabled")
        self.status.config(text="Translating…")
        threading.Thread(target=self._worker, args=(text, self.lang.get(), self.script.get()), daemon=True).start()

    def _worker(self, text: str, lang: str, script: str) -> None:
        try:
            result = self.client.translate(text, lang, script)
            self.after(0, self._show, result.translation, f"{result.model} · {result.duration_ms} ms")
        except TranslatorError as e:
            self.after(0, self._error, str(e))

    def _show(self, translation: str, meta: str) -> None:
        self.output.config(state="normal")
        self.output.delete("1.0", "end")
        self.output.insert("1.0", translation)
        self.output.config(state="disabled")
        self.status.config(text=meta)
        self.button.config(state="normal")

    def _error(self, message: str) -> None:
        self.status.config(text="")
        self.button.config(state="normal")
        messagebox.showerror("Darija Translator", message)


if __name__ == "__main__":
    App().mainloop()
