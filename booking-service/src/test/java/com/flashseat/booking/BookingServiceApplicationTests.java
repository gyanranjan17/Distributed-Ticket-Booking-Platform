package com.flashseat.booking;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@org.springframework.test.context.TestPropertySource(properties = "flashseat.security.enabled=false")
@SpringBootTest
class BookingServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
