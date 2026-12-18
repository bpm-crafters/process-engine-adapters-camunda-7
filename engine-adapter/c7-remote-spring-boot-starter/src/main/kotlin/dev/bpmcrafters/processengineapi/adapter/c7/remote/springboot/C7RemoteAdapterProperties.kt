package dev.bpmcrafters.processengineapi.adapter.c7.remote.springboot

import dev.bpmcrafters.processengineapi.adapter.c7.remote.springboot.C7RemoteAdapterProperties.Companion.DEFAULT_PREFIX
import dev.bpmcrafters.processengineapi.adapter.c7.remote.deploy.DeploymentApiImpl
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.DeprecatedConfigurationProperty
import org.springframework.boot.context.properties.NestedConfigurationProperty
import java.time.Duration

@ConfigurationProperties(prefix = DEFAULT_PREFIX)
class C7RemoteAdapterProperties(
  /**
   * Flag to enable or disable the entire C7 remote adapter.
   */
  val enabled: Boolean = false,
  /**
   * Configuration for external service tasks.
   */
  @NestedConfigurationProperty
  val serviceTasks: ServiceTasks,

  /**
   * Configuration of user tasks.
   */
  @NestedConfigurationProperty
  val userTasks: UserTasks,

  /**
   * Configuration of resource deployment.
   */
  @NestedConfigurationProperty
  val deployment: Deployment = Deployment(),
) {

  companion object {
    const val DEFAULT_PREFIX = "dev.bpm-crafters.process-api.adapter.c7remote"
  }

  /**
   * Configuration for resource deployment.
   */
  data class Deployment(
    /**
     * If `true`, only changed resources of a bundle are deployed as new versions; unchanged ones keep their version.
     */
    val deployOnlyOnChange: Boolean = false,
    /**
     * Deployment name. Duplicates are filtered only among deployments of the same name and source, so services sharing an engine should use their own name.
     */
    val name: String = DeploymentApiImpl.DEFAULT_DEPLOYMENT_NAME,
    /**
     * Deployment source, which also scopes duplicate filtering.
     */
    val source: String? = null,
  )

  /**
   * Configuration for user task handling.
   */
  data class UserTasks(
    /**
     * Delivery strategy for user tasks.
     */
    val deliveryStrategy: UserTaskDeliveryStrategy,
    /**
     * Fixed rate for scheduled user task delivery.
     */
    @get:DeprecatedConfigurationProperty(replacement = "$DEFAULT_PREFIX.user-tasks.schedule-delivery-fixed-rate")
    val scheduleDeliveryFixedRateInSeconds: Long = 5L,
    /**
     * Should an initial pull be executed on startup.
     */
    val executeInitialPullOnStartup: Boolean = true,
    /**
     * Should the initial pull run asynchronously on the user task worker executor.
     */
    val executeInitialPullAsync: Boolean = false,
    /**
     * Should variables be deserialized on server?
     */
    val deserializeOnServer: Boolean = false,
    /**
     * Delay between scheduled deliveries, e.g. `200ms`. Takes precedence over `schedule-delivery-fixed-rate-in-seconds`. Must be at least 1ms.
     */
    val scheduleDeliveryFixedRate: Duration? = null,
  ) {
    val scheduleDeliveryIntervalInMilliseconds: Long
      get() = (scheduleDeliveryFixedRate ?: Duration.ofSeconds(scheduleDeliveryFixedRateInSeconds)).toMillis()

    init {
      require(scheduleDeliveryFixedRate == null || scheduleDeliveryFixedRate.toMillis() > 0) { "schedule-delivery-fixed-rate must be at least 1ms, but was $scheduleDeliveryFixedRate." }
    }
  }

  /**
   * Configuration for external service task handling.
   */
  data class ServiceTasks(
    /**
     * Default id of the worker used for the external task.
     */
    val workerId: String,
    /**
     * Max count of external tasks to fetch. Defaults to 100.
     */
    val maxTaskCount: Int = 100,
    /**
     * Time in seconds to lock external task. Default to 10.
     */
    val lockTimeInSeconds: Long = 10L,
    /**
     * Retry timout in seconds.
     */
    val retryTimeoutInSeconds: Long = 10L,
    /**
     * Fixed rate for scheduled user task delivery.
     */
    @get:DeprecatedConfigurationProperty(replacement = "$DEFAULT_PREFIX.service-tasks.schedule-delivery-fixed-rate")
    val scheduleDeliveryFixedRateInSeconds: Long = 13L,
    /**
     * Delivery strategy for external service tasks.
     */
    val deliveryStrategy: ExternalServiceTaskDeliveryStrategy,
    /**
     * Should an initial pull be executed on startup.
     */
    val executeInitialPullOnStartup: Boolean = true,
    /**
     * Should the initial pull run asynchronously on the service task worker executor.
     */
    val executeInitialPullAsync: Boolean = false,
    /**
     * Default initial number of retries.
     */
    val retries: Int = 3,
    /**
     * Should variables be deserialized on server?
     */
    val deserializeOnServer: Boolean = false,
    /**
     * External task executor thread pool size.
     */
    val workerThreadPoolSize: Int = 10,
    /**
     * External task executor queue capacity.
     */
    val workerThreadPoolQueueCapacity: Int = 50,
    /**
     * Delay between scheduled deliveries, e.g. `200ms`. Takes precedence over `schedule-delivery-fixed-rate-in-seconds`. Must be at least 1ms.
     */
    val scheduleDeliveryFixedRate: Duration? = null,
  ) {
    val scheduleDeliveryIntervalInMilliseconds: Long
      get() = (scheduleDeliveryFixedRate ?: Duration.ofSeconds(scheduleDeliveryFixedRateInSeconds)).toMillis()

    init {
      require(scheduleDeliveryFixedRate == null || scheduleDeliveryFixedRate.toMillis() > 0) { "schedule-delivery-fixed-rate must be at least 1ms, but was $scheduleDeliveryFixedRate." }
    }
  }

  /**
   * Strategy how the user tasks are delivered to subscriptions.
   */
  enum class UserTaskDeliveryStrategy {

    /**
     * Delivery via scheduler.
     */
    REMOTE_SCHEDULED,

    /**
     * Custom delivery.
     */
    CUSTOM,

    /**
     * Disabled delivery
     */
    DISABLED
  }


  /**
   * Strategy how the external service tasks are delivered to subscriptions.
   */
  enum class ExternalServiceTaskDeliveryStrategy {
    /**
     * Delivery via scheduler.
     */
    REMOTE_SCHEDULED,

    /**
     * Delivery via subscription of the official external task client.
     */
    REMOTE_SUBSCRIBED,

    /**
     * Custom delivery.
     */
    CUSTOM,

    /**
     * Disabled delivery
     */
    DISABLED
  }
}
