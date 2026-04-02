package pt.tecnico.blockchainist.node.domain;

/**
 * Represents a user's wallet in the blockchain system.
 */
public class Wallet {

    private final String userId;
    private long balance;

    public Wallet(String userId, long initialBalance) {
        this.userId = userId;
        this.balance = initialBalance;
    }

    public String getUserId() {
        return userId;
    }

    public long getBalance() {
        return balance;
    }

    public void setBalance(long balance) {
        this.balance = balance;
    }
}