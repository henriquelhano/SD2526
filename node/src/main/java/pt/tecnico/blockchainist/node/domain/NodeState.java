package pt.tecnico.blockchainist.node.domain;

import pt.tecnico.blockchainist.contract.Block;
import pt.tecnico.blockchainist.contract.Transaction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


/**
 * Represents the state of a blockchain node.
 */
public class NodeState {

    /** Set flag to True to print debug messages
     * The flag can be set using the -Debug command line option*/
    private static final boolean DEBUG_FLAG = System.getProperty("debug") != null;
    
    /** Map of wallet identifiers to their corresponding Wallet objects. */
    private final Map<String, Wallet> wallets = new HashMap<>();

    /** Ordered list of all applied transactions (ledger). */
    private final List<Transaction> ledger = new ArrayList<>();

    /** Map of transactions to error messages from last block application. */
    private final Map<Transaction, String> failedTransactions = new HashMap<>();

    /**
     * Set of transactions already applied locally (C.1 optimistic execution).
     * When the block arrives, these are skipped to avoid double application.
     */
    private final Set<Transaction> locallyApplied = new HashSet<>();

    /**
     * Set of wallet IDs currently involved in a pending local transfer (C.1).
     * Used to detect conflicting transfers that cannot be optimistically executed.
     */
    private final Set<String> pendingWallets = new HashSet<>();

    /** Create a new node state with a central bank's initial wallet. */
    public NodeState() {
        wallets.put("bc", new Wallet("BC", 1000L));
    }

    // -----------------------------------
    // VALIDATIONS (do not modify state)
    // -----------------------------------

    /**
     * Validates whether a wallet can be created.
     */
    public synchronized void validateCreateWallet(String userId, String walletId) {
        if (wallets.containsKey(walletId)) {
            throw new IllegalArgumentException("Wallet already exists");
        }
    }

    /**
     * Validates whether a wallet can be deleted.
     */
    public synchronized void validateDeleteWallet(String userId, String walletId) {
        Wallet wallet = wallets.get(walletId);
        if (wallet == null) {
            throw new IllegalArgumentException("Wallet does not exist");
        }
        if (!wallet.getUserId().equals(userId)) {
            throw new IllegalArgumentException("Wallet does not belong to user");
        }
        if (wallet.getBalance() != 0L) {
            throw new IllegalStateException("Wallet balance must be zero");
        }
    }

    /** 
     * Validate whether a transfer operation can be executed. 
     */
    public synchronized void validateTransfer(String srcUserId, String srcWalletId, String dstWalletId, long amount) {
        if (amount <= 0L) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        Wallet src = wallets.get(srcWalletId);
        if (src == null) {
            throw new IllegalArgumentException("Source wallet does not exist");
        }
        Wallet dst = wallets.get(dstWalletId);
        if (dst == null) {
            throw new IllegalArgumentException("Destination wallet does not exist");
        }
        if (!src.getUserId().equals(srcUserId)) {
            throw new IllegalArgumentException("Wallet does not belong to user");
        }
        if (src.getBalance() < amount) {
            throw new IllegalStateException("Insufficient balance");
        }
    }

    // ---------------------
    // C.1 LOCAL EXECUTION
    // ---------------------

    /**
     * Checks whether a transfer can be optimistically executed locally.
     * A transfer is optimizable if neither wallet is involved in a pending local transfer.
     */
    public synchronized boolean isOptimizable(String srcWalletId, String dstWalletId) {
        return !pendingWallets.contains(srcWalletId) && !pendingWallets.contains(dstWalletId);
    }

    public synchronized String getWalletOwner(String walletId) {
        Wallet wallet = wallets.get(walletId);
        return wallet != null ? wallet.getUserId() : null;
    }

    /**
     * Applies a transfer locally before broadcasting to the sequencer (C.1).
     * Marks the wallets as pending and the transaction as locally applied.
     */
    public synchronized void applyTransferLocally(Transaction tx) {
        String srcWalletId = tx.getTransfer().getSrcWalletId();
        String dstWalletId = tx.getTransfer().getDstWalletId();
        String srcUserId = tx.getTransfer().getSrcUserId();
        long amount = tx.getTransfer().getValue();

        validateTransfer(srcUserId, srcWalletId, dstWalletId, amount);

        Wallet src = wallets.get(srcWalletId);
        Wallet dst = wallets.get(dstWalletId);
        src.setBalance(src.getBalance() - amount);
        dst.setBalance(dst.getBalance() + amount);

        locallyApplied.add(tx);
        pendingWallets.add(srcWalletId);
        pendingWallets.add(dstWalletId);
    }

    // ---------------------
    // APPLY (modify state) 
    // ---------------------

    public synchronized void apply(Block block) {
        if (DEBUG_FLAG) {
            System.err.println("Applying block #" + block.getBlockNumber()
                    + " with " + block.getTransactionsCount() + " transactions");
        }

        for (Transaction tx : block.getTransactionsList()) {
            try {
                switch (tx.getOperationCase()) {

                case CREATE_WALLET:
                    applyCreateWallet(tx.getCreateWallet().getUserId(), tx.getCreateWallet().getWalletId());
                    ledger.add(tx);
                    break;

                case DELETE_WALLET:
                    applyDeleteWallet(tx.getDeleteWallet().getUserId(), tx.getDeleteWallet().getWalletId());
                    ledger.add(tx);
                    break;

                case TRANSFER:
                    if (locallyApplied.remove(tx)) { // Transaction was optimistically applied locally, skip to avoid double application
                        pendingWallets.remove(tx.getTransfer().getSrcWalletId());
                        pendingWallets.remove(tx.getTransfer().getDstWalletId());
                        ledger.add(tx);
                    } else {
                        applyTransfer(tx.getTransfer().getSrcUserId(),tx.getTransfer().getSrcWalletId(),tx.getTransfer().getDstWalletId(),tx.getTransfer().getValue());
                        ledger.add(tx);
                    }
                    break;

                default:
                    System.err.println("Unknown transaction type: " + tx.getOperationCase());
                    break;
                }

            } catch (RuntimeException e) {
                failedTransactions.put(tx, e.getMessage());
            }
        }
    }

    /**
     * Applies a wallet creation operation.
     */
    private void applyCreateWallet(String userId, String walletId) {
        validateCreateWallet(userId, walletId);
        wallets.put(walletId, new Wallet(userId, 0L));
        if (DEBUG_FLAG) {
            System.err.println("Applying create wallet: " + userId + ", " + walletId);
        }
    }

    /**
     * Applies a wallet deletion operation.
     */
    private void applyDeleteWallet(String userId, String walletId) {
        validateDeleteWallet(userId, walletId);
        wallets.remove(walletId);
        if (DEBUG_FLAG) {
            System.err.println("Applying delete wallet: " + userId + ", " + walletId);
        }
    }

    /**
     * Applies a transfer operation between wallets.
     */
    private void applyTransfer(String srcUserId, String srcWalletId, String dstWalletId, long amount) {
        validateTransfer(srcUserId, srcWalletId, dstWalletId, amount);
        Wallet src = wallets.get(srcWalletId);
        Wallet dst = wallets.get(dstWalletId);
        
        src.setBalance(src.getBalance() - amount);
        dst.setBalance(dst.getBalance() + amount);
        if (DEBUG_FLAG) {
            System.err.println("Applying transfer: " + srcUserId + ", " + srcWalletId + " -> " + dstWalletId + ": " + amount);
        }
    }
    
    // -----------------------------
    // READ-ONLY
    // -----------------------------

    /**
     * Returns the current balance of a wallet.
     */
    public synchronized long readBalance(String walletId) {
        Wallet wallet = wallets.get(walletId);
        if (wallet == null) {
            throw new IllegalArgumentException("Wallet does not exist");
        }
        return wallet.getBalance();
    }

    /**
     * Returns a copy of the blockchain ledger.
     */
    public synchronized List<Transaction> getBlockchainState() {
        return new ArrayList<>(ledger);
    }

    /**
     * Returns the error message for a failed transaction, or null if it succeeded.
     */
    public synchronized String getFailureMessage(Transaction tx) {
        return failedTransactions.remove(tx);
    }
}