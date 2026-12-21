package io.github.surang.mentorloop.data

/**
 * Testable boundary for the API key secret. Production code uses Android Keystore-backed
 * encryption; tests use an in-memory fake.
 */
interface ApiKeyStore {
    suspend fun save(apiKey: String)

    suspend fun load(): String?

    suspend fun clear()
}

/**
 * In-memory secret store for the test container and deterministic tests. Never used by the
 * production container.
 */
class InMemoryApiKeyStore(initial: String? = null) : ApiKeyStore {
    private var apiKey: String? = initial

    override suspend fun save(apiKey: String) {
        this.apiKey = apiKey
    }

    override suspend fun load(): String? = apiKey

    override suspend fun clear() {
        apiKey = null
    }
}
