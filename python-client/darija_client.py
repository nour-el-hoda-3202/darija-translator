"""Python client for the Darija Translator REST service (standard library only).

Examples:
    python darija_client.py "Hello, how are you?"
    python darija_client.py --script latin --source French "Bonjour mon ami"
    python darija_client.py -i            # interactive mode
"""
from __future__ import annotations

import argparse
import base64
import json
import os
import sys
import urllib.error
import urllib.request
from dataclasses import dataclass


class TranslatorError(Exception):
    """Raised when the service cannot translate the text."""


@dataclass
class Translation:
    source_text: str
    translation: str
    source_language: str
    script: str
    model: str
    duration_ms: int


class DarijaTranslatorClient:
    def __init__(self, base_url: str = "http://localhost:8080", username: str = "darija",
                 password: str = "darija2025", timeout: float = 90.0) -> None:
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        token = base64.b64encode(f"{username}:{password}".encode("utf-8")).decode("ascii")
        self._auth = f"Basic {token}"

    def health(self) -> dict:
        with urllib.request.urlopen(f"{self.base_url}/api/health", timeout=10) as resp:
            return json.load(resp)

    def translate(self, text: str, source_language: str = "auto", script: str = "arabic") -> Translation:
        body = json.dumps({"text": text, "sourceLanguage": source_language, "script": script}).encode("utf-8")
        request = urllib.request.Request(
            f"{self.base_url}/api/translator/translate",
            data=body,
            method="POST",
            headers={
                "Content-Type": "application/json",
                "Accept": "application/json",
                "Authorization": self._auth,
            },
        )
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as resp:
                data = json.load(resp)
        except urllib.error.HTTPError as e:
            if e.code == 401:
                raise TranslatorError("Authentication failed (401): check username/password") from e
            try:
                message = json.load(e).get("message", e.reason)
            except (ValueError, AttributeError):
                message = e.reason
            raise TranslatorError(f"Service error ({e.code}): {message}") from e
        except urllib.error.URLError as e:
            raise TranslatorError(f"Cannot reach {self.base_url}: {e.reason}") from e

        return Translation(
            source_text=data["sourceText"],
            translation=data["translation"],
            source_language=data["sourceLanguage"],
            script=data["script"],
            model=data["model"],
            duration_ms=data["durationMs"],
        )


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Translate text into Moroccan Darija")
    parser.add_argument("text", nargs="*", help="text to translate")
    parser.add_argument("-s", "--source", default="auto", help="source language (default: auto)")
    parser.add_argument("--script", choices=["arabic", "latin"], default="arabic", help="output script")
    parser.add_argument("-i", "--interactive", action="store_true", help="interactive mode")
    parser.add_argument("--url", default=os.getenv("TRANSLATOR_URL", "http://localhost:8080"))
    parser.add_argument("--user", default=os.getenv("TRANSLATOR_USER", "darija"))
    parser.add_argument("--password", default=os.getenv("TRANSLATOR_PASSWORD", "darija2025"))
    args = parser.parse_args(argv)

    # Make sure Arabic prints correctly on Windows consoles.
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    client = DarijaTranslatorClient(args.url, args.user, args.password)

    def run(text: str) -> bool:
        try:
            result = client.translate(text, args.source, args.script)
        except TranslatorError as e:
            print(f"Error: {e}", file=sys.stderr)
            return False
        print(result.translation)
        print(f"  [{result.model}, {result.duration_ms} ms]", file=sys.stderr)
        return True

    if args.interactive or not args.text:
        print("Darija Translator - type a sentence (empty line or Ctrl+C to quit)")
        try:
            while True:
                line = input("> ").strip()
                if not line:
                    break
                run(line)
        except (EOFError, KeyboardInterrupt):
            print()
        return 0

    return 0 if run(" ".join(args.text)) else 1


if __name__ == "__main__":
    sys.exit(main())
