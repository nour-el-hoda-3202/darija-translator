<?php
declare(strict_types=1);

/**
 * Minimal PHP client for the Darija Translator REST service (Basic auth, JSON).
 */
final class TranslatorClient
{
    public function __construct(
        private string $baseUrl = 'http://localhost:8080',
        private string $username = 'darija',
        private string $password = 'darija2025',
        private int $timeout = 90
    ) {
        $this->baseUrl = rtrim($this->baseUrl, '/');
    }

    /**
     * Calls POST /api/translator/translate.
     *
     * @return array{translation:string, model:string, durationMs:int, sourceLanguage:string, script:string}
     * @throws RuntimeException on network, authentication or server error
     */
    public function translate(string $text, string $sourceLanguage = 'auto', string $script = 'arabic'): array
    {
        $payload = json_encode(
            ['text' => $text, 'sourceLanguage' => $sourceLanguage, 'script' => $script],
            JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR
        );

        $ch = curl_init($this->baseUrl . '/api/translator/translate');
        curl_setopt_array($ch, [
            CURLOPT_POST           => true,
            CURLOPT_POSTFIELDS     => $payload,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_HTTPAUTH       => CURLAUTH_BASIC,
            CURLOPT_USERPWD        => $this->username . ':' . $this->password,
            CURLOPT_HTTPHEADER     => ['Content-Type: application/json', 'Accept: application/json'],
            CURLOPT_TIMEOUT        => $this->timeout,
            CURLOPT_CONNECTTIMEOUT => 5,
        ]);
        $body = curl_exec($ch);
        if ($body === false) {
            $error = curl_error($ch);
            curl_close($ch);
            throw new RuntimeException("Cannot reach the translation service: $error");
        }
        $status = (int) curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);

        $data = json_decode((string) $body, true);
        if ($status === 401) {
            throw new RuntimeException('Authentication failed (401): check username/password.');
        }
        if ($status !== 200 || !is_array($data)) {
            $message = is_array($data) && isset($data['message']) ? $data['message'] : (string) $body;
            throw new RuntimeException("Service error ($status): $message");
        }
        return $data;
    }
}
