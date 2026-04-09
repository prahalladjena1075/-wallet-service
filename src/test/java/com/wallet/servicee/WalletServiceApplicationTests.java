package com.wallet.servicee;

import com.wallet.dto.WalletRequest;
import com.wallet.entity.Wallet;
import com.wallet.exception.InsufficientFundsException;
import com.wallet.exception.WalletNotFoundException;
import com.wallet.repository.WalletRepository;
import com.wallet.service.WalletService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {
    @Mock
    private WalletRepository walletRepository;
    @InjectMocks
    private WalletService walletService;
    private UUID walletId;
    private Wallet wallet;

    @BeforeEach
    void setUp() {
        walletId = UUID.randomUUID();
        wallet = new Wallet(walletId);
        wallet.setBalance(BigDecimal.valueOf(100));
    }

    @Test
    void deposit_ShouldIncreaseBalance() {
        when(walletRepository.findByIdWithPessimisticLock(walletId)).thenReturn(Optional.of(wallet));
        when(walletRepository.save(any())).thenReturn(wallet);

        WalletRequest request = new WalletRequest();
        request.setWalletId(walletId);
        request.setOperationType(WalletRequest.OperationType.DEPOSIT);
        request.setAmount(BigDecimal.valueOf(50));

        var response = walletService.processOperation(request);
        assertEquals(BigDecimal.valueOf(150), response.getBalance());
        verify(walletRepository).save(wallet);
    }

    @Test
    void withdraw_WithSufficientFunds_ShouldDecreaseBalance() {
        when(walletRepository.findByIdWithPessimisticLock(walletId)).thenReturn(Optional.of(wallet));
        when(walletRepository.save(any())).thenReturn(wallet);

        WalletRequest request = new WalletRequest();
        request.setWalletId(walletId);
        request.setOperationType(WalletRequest.OperationType.WITHDRAW);
        request.setAmount(BigDecimal.valueOf(30));

        var response = walletService.processOperation(request);
        assertEquals(BigDecimal.valueOf(70), response.getBalance());
    }

    @Test
    void withdraw_InsufficientFunds_ShouldThrowException() {
        when(walletRepository.findByIdWithPessimisticLock(walletId)).thenReturn(Optional.of(wallet));

        WalletRequest request = new WalletRequest();
        request.setWalletId(walletId);
        request.setOperationType(WalletRequest.OperationType.WITHDRAW);
        request.setAmount(BigDecimal.valueOf(200));

        assertThrows(InsufficientFundsException.class, () -> walletService.processOperation(request));
        verify(walletRepository, never()).save(any());
    }

    @Test
    void getBalance_WhenWalletExists_ShouldReturnBalance() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));
        var response = walletService.getBalance(walletId);
        assertEquals(BigDecimal.valueOf(100), response.getBalance());
    }

    @Test
    void getBalance_WhenWalletNotFound_ShouldThrowException() {
        when(walletRepository.findById(walletId)).thenReturn(Optional.empty());
        assertThrows(WalletNotFoundException.class, () -> walletService.getBalance(walletId));
    }
}