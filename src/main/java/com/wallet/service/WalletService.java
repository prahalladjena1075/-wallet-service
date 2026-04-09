package com.wallet.service;

import com.wallet.dto.WalletRequest;
import com.wallet.dto.WalletResponse;
import com.wallet.entity.Wallet;
import com.wallet.exception.InsufficientFundsException;
import com.wallet.exception.WalletNotFoundException;
import com.wallet.repository.WalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class WalletService {
    private static final Logger log = LoggerFactory.getLogger(WalletService.class);
    private final WalletRepository walletRepository;

    public WalletService(WalletRepository walletRepository) {
        this.walletRepository = walletRepository;
    }

    @Retryable(
        retryFor = {CannotAcquireLockException.class, DataIntegrityViolationException.class},
        maxAttempts = 3,
        backoff = @Backoff(delay = 100, multiplier = 2)
    )
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public WalletResponse processOperation(WalletRequest request) {
        UUID walletId = request.getWalletId();
        Wallet wallet = walletRepository.findByIdWithPessimisticLock(walletId)
            .orElseGet(() -> createNewWallet(walletId));

        BigDecimal newBalance = calculateNewBalance(wallet.getBalance(), request);
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);
        
        log.info("Processed {} of {} for wallet {}. New balance: {}", 
                 request.getOperationType(), request.getAmount(), walletId, newBalance);
        
        return new WalletResponse(walletId, newBalance);
    }

    @Transactional(readOnly = true)
    public WalletResponse getBalance(UUID walletId) {
        Wallet wallet = walletRepository.findById(walletId)
            .orElseThrow(() -> new WalletNotFoundException("Wallet not found: " + walletId));
        return new WalletResponse(walletId, wallet.getBalance());
    }

    private Wallet createNewWallet(UUID walletId) {
        Wallet newWallet = new Wallet(walletId);
        return walletRepository.save(newWallet);
    }

    private BigDecimal calculateNewBalance(BigDecimal currentBalance, WalletRequest request) {
        BigDecimal amount = request.getAmount();
        switch (request.getOperationType()) {
            case DEPOSIT:
                return currentBalance.add(amount);
            case WITHDRAW:
                if (currentBalance.compareTo(amount) < 0) {
                    throw new InsufficientFundsException(
                        "Insufficient funds. Available: " + currentBalance + ", Requested: " + amount);
                }
                return currentBalance.subtract(amount);
            default:
                throw new IllegalArgumentException("Unsupported operation");
        }
    }
}