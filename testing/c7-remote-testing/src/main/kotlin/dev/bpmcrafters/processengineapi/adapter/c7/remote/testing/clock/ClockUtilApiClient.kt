package dev.bpmcrafters.processengineapi.adapter.c7.remote.testing.clock

import org.camunda.community.rest.client.config.ClientConfiguration
import org.springframework.cloud.openfeign.FeignClient

@FeignClient(name="clock-util", url= $$"${feign.client.config.clock-util.url:${feign.client.config.default.url:http://localhost:8080/engine-rest}}", configuration = [ ClientConfiguration::class ])
interface ClockUtilApiClient : ClockUtilApi {
}
