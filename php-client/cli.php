<?php
declare(strict_types=1);

/**
 * Command-line usage:
 *   php cli.php "Hello, how are you?"
 *   php cli.php --script=latin --source=French "Bonjour tout le monde"
 */
require __DIR__ . '/TranslatorClient.php';

$options = getopt('', ['source:', 'script:', 'url:', 'user:', 'password:'], $restIndex);
$text = implode(' ', array_slice($argv, $restIndex));
if ($text === '') {
    fwrite(STDERR, "Usage: php cli.php [--source=English] [--script=arabic|latin] \"text to translate\"\n");
    exit(1);
}

$client = new TranslatorClient(
    $options['url'] ?? (getenv('TRANSLATOR_URL') ?: 'http://localhost:8080'),
    $options['user'] ?? (getenv('TRANSLATOR_USER') ?: 'darija'),
    $options['password'] ?? (getenv('TRANSLATOR_PASSWORD') ?: 'darija2025')
);

try {
    $result = $client->translate($text, $options['source'] ?? 'auto', $options['script'] ?? 'arabic');
    echo $result['translation'], PHP_EOL;
    fwrite(STDERR, sprintf("[%s, %d ms]\n", $result['model'], $result['durationMs']));
} catch (RuntimeException $e) {
    fwrite(STDERR, 'Error: ' . $e->getMessage() . PHP_EOL);
    exit(2);
}
