<?php
declare(strict_types=1);

require __DIR__ . '/TranslatorClient.php';

// Configuration (environment variables override the defaults)
$client = new TranslatorClient(
    getenv('TRANSLATOR_URL') ?: 'http://localhost:8080',
    getenv('TRANSLATOR_USER') ?: 'darija',
    getenv('TRANSLATOR_PASSWORD') ?: 'darija2025'
);

$languages = ['auto' => 'Auto-detect', 'English' => 'English', 'French' => 'Français',
              'Spanish' => 'Español', 'Modern Standard Arabic' => 'العربية الفصحى'];

$text = trim($_POST['text'] ?? '');
$source = array_key_exists($_POST['source'] ?? '', $languages) ? $_POST['source'] : 'auto';
$script = ($_POST['script'] ?? 'arabic') === 'latin' ? 'latin' : 'arabic';
$result = null;
$error = null;

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    if ($text === '') {
        $error = 'Please enter some text.';
    } else {
        try {
            $result = $client->translate($text, $source, $script);
        } catch (RuntimeException $e) {
            $error = $e->getMessage();
        }
    }
}

function e(string $s): string
{
    return htmlspecialchars($s, ENT_QUOTES, 'UTF-8');
}
?>
<!doctype html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Darija Translator – PHP client</title>
    <style>
        :root { --red:#c1272d; --green:#006233; --bg:#f7f5f2; --border:#dedad4; }
        * { box-sizing: border-box; }
        body { margin:0; background:var(--bg); font:16px/1.5 system-ui, sans-serif; color:#1d1d1f; }
        .wrap { max-width:720px; margin:40px auto; padding:0 16px; }
        h1 { margin:0 0 4px; } p.sub { margin:0 0 20px; color:#6b6b70; }
        form, .result { background:#fff; border:1px solid var(--border); border-radius:12px; padding:16px; }
        textarea, select { width:100%; font:inherit; padding:10px; border:1px solid var(--border); border-radius:8px; }
        .row { display:flex; gap:10px; margin:10px 0; } .row select { flex:1; }
        button { background:var(--red); color:#fff; border:0; border-radius:8px; padding:10px 18px; font:inherit; font-weight:600; cursor:pointer; }
        .result { margin-top:16px; }
        .translation { font-size:24px; margin:4px 0 8px; }
        .meta { font-size:12px; color:#6b6b70; }
        .error { margin-top:16px; padding:12px; border-radius:8px; background:#fde8e7; color:#b42318; }
        .speak { background:var(--green); padding:6px 12px; font-size:14px; }
    </style>
</head>
<body>
<div class="wrap">
    <h1>🇲🇦 Darija Translator</h1>
    <p class="sub">PHP client for the LLM-powered RESTful web service</p>

    <form method="post">
        <textarea name="text" rows="5" placeholder="Type the text to translate…" required><?= e($text) ?></textarea>
        <div class="row">
            <select name="source">
                <?php foreach ($languages as $value => $label): ?>
                    <option value="<?= e($value) ?>" <?= $value === $source ? 'selected' : '' ?>><?= e($label) ?></option>
                <?php endforeach; ?>
            </select>
            <select name="script">
                <option value="arabic" <?= $script === 'arabic' ? 'selected' : '' ?>>Arabic script</option>
                <option value="latin" <?= $script === 'latin' ? 'selected' : '' ?>>Latin (Arabizi)</option>
            </select>
        </div>
        <button type="submit">Translate to Darija</button>
    </form>

    <?php if ($error): ?>
        <div class="error"><?= e($error) ?></div>
    <?php endif; ?>

    <?php if ($result): ?>
        <div class="result">
            <div class="translation" dir="auto" id="translation"><?= e($result['translation']) ?></div>
            <button class="speak" type="button" onclick="speak()">🔊 Read aloud</button>
            <p class="meta"><?= e($result['model']) ?> · <?= (int) $result['durationMs'] ?> ms · user <?= e((string) ($result['user'] ?? '')) ?></p>
        </div>
        <script>
            function speak() {
                const u = new SpeechSynthesisUtterance(document.getElementById('translation').textContent);
                u.lang = <?= json_encode($script === 'latin' ? 'fr-FR' : 'ar-MA') ?>;
                speechSynthesis.cancel();
                speechSynthesis.speak(u);
            }
        </script>
    <?php endif; ?>
</div>
</body>
</html>
