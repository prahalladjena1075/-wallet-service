package com.wallet.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.wallet.dto.WalletRequest;
import com.wallet.entity.Wallet;
import com.wallet.repository.WalletRepository;

import org.testcontainers.junit.jupiter.Container;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WalletIntegrationTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15")
            .withDatabaseName("testdb")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private WalletRepository walletRepository;

    @Test
    void testDepositAndWithdraw() {
        UUID walletId = UUID.randomUUID();
        
        // Deposit
        WalletRequest deposit = new WalletRequest();
        deposit.setWalletId(walletId);
        deposit.setOperationType(WalletRequest.OperationType.DEPOSIT);
        deposit.setAmount(BigDecimal.valueOf(200));
        ResponseEntity<?> depositResp = restTemplate.postForEntity("/api/v1/wallet", deposit, Object.class);
        assertThat(depositResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        
        // Check balance
        ResponseEntity<String> getResp = restTemplate.getForEntity("/api/v1/wallets/" + walletId, String.class);
        assertThat(getResp.getBody()).contains("200");
        
        // Withdraw
        WalletRequest withdraw = new WalletRequest();
        withdraw.setWalletId(walletId);
        withdraw.setOperationType(WalletRequest.OperationType.WITHDRAW);
        withdraw.setAmount(BigDecimal.valueOf(50));
        ResponseEntity<?> withdrawResp = restTemplate.postForEntity("/api/v1/wallet", withdraw, Object.class);
        assertThat(withdrawResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        
        // Final balance
        getResp = restTemplate.getForEntity("/api/v1/wallets/" + walletId, String.class);
        assertThat(getResp.getBody()).contains("150");
    }

    @Test
    void testConcurrentUpdates() throws InterruptedException {
        UUID walletId = UUID.randomUUID();
        walletRepository.save(new Wallet(walletId));
        
        int threads = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(threads);
        AtomicInteger successCount = new AtomicInteger();
        
        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                try {
                    WalletRequest request = new WalletRequest();
                    request.setWalletId(walletId);
                    request.setOperationType(WalletRequest.OperationType.DEPOSIT);
                    request.setAmount(BigDecimal.valueOf(10));
                    ResponseEntity<?> resp = restTemplate.postForEntity("/api/v1/wallet", request, Object.class);
                    if (resp.getStatusCode().is2xxSuccessful()) successCount.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }
        latch.await();
        executor.shutdown();
        
        Wallet finalWallet = walletRepository.findById(walletId).orElseThrow();
        //  use compareTo to avoid scale mismatch (e.g., 250.00 vs 250)
        assertThat(finalWallet.getBalance().compareTo(BigDecimal.valueOf(successCount.get() * 10))).isEqualTo(0);
    }
}