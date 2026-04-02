package pt.tecnico.blockchainist.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import pt.tecnico.blockchainist.client.grpc.ClientNodeService;
import pt.tecnico.blockchainist.contract.CreateWalletResponse;
import pt.tecnico.blockchainist.contract.DeleteWalletResponse;
import pt.tecnico.blockchainist.contract.GetBlockchainStateResponse;
import pt.tecnico.blockchainist.contract.ReadBalanceResponse;
import pt.tecnico.blockchainist.contract.TransferResponse;

import static io.grpc.Status.Code.UNAVAILABLE;

public class CommandProcessor {

    private static final String SPACE = " ";
    private static final String CREATE_BLOCKING = "C";
    private static final String CREATE_ASYNC = "c";
    private static final String DELETE_BLOCKING = "E";
    private static final String DELETE_ASYNC = "e";
    private static final String BALANCE_BLOCKING = "S";
    private static final String TRANSFER_BLOCKING = "T";
    private static final String TRANSFER_ASYNC = "t";
    private static final String DEBUG_BLOCKCHAIN_STATE = "B";
    private static final String PAUSE = "P";
    private static final String EXIT = "X";

    private static final Pattern ID_PATTERN = Pattern.compile("^[a-zA-Z0-9]+$");

    private final AtomicLong commandCounter = new AtomicLong(0);
    private final ArrayList<ClientNodeService> nodes;
    private final List<String> names = List.of("BC", "Alice", "Bob", "Charlie", "David", "Emma", "Fred", "Ginger", "Henry", "Iris");

    /**
     * Creates a new CommandProcessor.
     */
    public CommandProcessor(ArrayList<ClientNodeService> nodes) {
        this.nodes = nodes;
    }

    /**
     * Starts the interactive user input loop.
     */
    void userInputLoop() {

        Scanner scanner = new Scanner(System.in);
        boolean exit = false;

        while (!exit) {
            System.out.print("\n> ");
            String line = scanner.nextLine().trim();
            String[] split = line.split(SPACE);
            try {
                switch (split[0]) {
                    case CREATE_BLOCKING:
                        this.create(split, true);
                        break;

                    case CREATE_ASYNC:
                        this.create(split, false);
                        break;

                    case DELETE_BLOCKING:
                        this.delete(split, true);
                        break;

                    case DELETE_ASYNC:
                        this.delete(split, false);
                        break;

                    case BALANCE_BLOCKING:
                        this.balance(split);
                        break;

                    case TRANSFER_BLOCKING:
                        this.transfer(split, true);
                        break;

                    case TRANSFER_ASYNC:
                        this.transfer(split, false);
                        break;

                    case DEBUG_BLOCKCHAIN_STATE:
                        this.debugBlockchainState(split);
                        break;

                    case PAUSE:
                        this.pause(split);
                        break;

                    case EXIT:
                        // Shutdown all gRPC channels before exiting
                        for (ClientNodeService node : nodes) {
                            node.shutdown();
                        }
                        exit = true;
                        break;

                    default:
                        printUsage();
                        break;
                }
            } catch (IllegalArgumentException e) {
                System.err.println("Error: " + e.getMessage());
                printUsage();
            }
        }
        scanner.close();
    }

    /**
     * Processes a wallet creation command.
     */
    private void create(String[] split, boolean isBlocking) {
        this.checkCreateCommandArgs(split);

        Long commandNumber = this.commandCounter.incrementAndGet();

        String userId = split[1];
        String walletId = split[2];
        Integer nodeIndex = Integer.parseInt(split[3]);
        Integer nodeDelay = Integer.parseInt(split[4]);
        
        if (isBlocking){
            // Case where the stub is a blocking stub 

            // Flag that checks if a node is available
            boolean success = false;
            for (int i = 0; i < nodes.size(); i++) {
                // Iterate through the nodes, to see all available
                int idx = nodeIndex + i;
                if (idx >= nodes.size()) {
                    idx = idx - nodes.size();
                }
                try {
                    nodes.get(idx).createWallet(userId, walletId, nodeDelay);
                    System.out.println("OK " + commandNumber);
                    success = true;
                    break;
                } catch (StatusRuntimeException e) {
                    if (e.getStatus().getCode() == UNAVAILABLE) {
                        System.err.println("Node " + (idx) + " unavailable, trying next node...");
                    } else {
                        System.err.println(commandNumber + " ERROR: " + e.getStatus().getDescription());
                        return;
                    }
                }
            }
            if (!success) {
                System.err.println(commandNumber + " ERROR: All nodes are unavailable");
            }
        } else {
            // The used stub is a non-blocking stub
            createWalletAsyncWithNodeFailure(userId, walletId, commandNumber, nodeDelay, nodeIndex,0);
        }
    }
    /**
     * Processes a wallet creation command, asynchronous.
     */
    private void createWalletAsyncWithNodeFailure(String userId, String walletId, Long commandNumber, int delay, int nodeIndex, int attemps) {
        if (attemps >= nodes.size()) {
            System.err.println(commandNumber + " ERROR: All nodes are unavailable");
            return;
        }
        int idx = nodeIndex + attemps;
        if (idx >= nodes.size()) {
            idx = idx - nodes.size();
        }
        final int idxFinal = idx;
        nodes.get(idx).createWalletAsync(userId, walletId, delay, new StreamObserver<CreateWalletResponse>() {
            @Override
            public void onNext(CreateWalletResponse response) {
                System.out.println("OK " + commandNumber);
            }

            @Override
            public void onError(Throwable t) {
                if (Status.fromThrowable(t).getCode() == UNAVAILABLE) {
                    System.err.println("Node " + (idxFinal) + " unavailable, trying next node...");
                    createWalletAsyncWithNodeFailure(userId, walletId, commandNumber, delay, nodeIndex, attemps + 1);
                } else {
                    System.err.println(commandNumber + " ERROR: " + t.getMessage());
                }
            }

            @Override
            public void onCompleted() {
            }
        });
    }

    /**
     * Processes a wallet deletion command.
     */
    private void delete(String[] split, boolean isBlocking) {
        this.checkDeleteCommandArgs(split);

        Long commandNumber = this.commandCounter.incrementAndGet();

        String userId = split[1];
        String walletId = split[2];
        Integer nodeIndex = Integer.parseInt(split[3]);
        Integer nodeDelay = Integer.parseInt(split[4]);

        if (isBlocking) {
            boolean success = false;
            // Iterate through the nodes, to see all available
            for (int i = 0; i < nodes.size(); i++) {
                int idx = nodeIndex + i;
                if (idx >= nodes.size()) {
                    idx = idx - nodes.size();
                }
                try {
                    nodes.get(idx).deleteWallet(userId, walletId, nodeDelay);
                    System.out.println("OK " + commandNumber);
                    success = true;
                    break;
                } catch (StatusRuntimeException e) {
                    if (e.getStatus().getCode() == UNAVAILABLE) {
                        System.err.println("Node " + (idx) + " unavailable, trying next node...");
                    } else {
                        System.err.println(commandNumber + " ERROR: " + e.getStatus().getDescription());
                        return;
                    }
                }
            }
            if (!success) {
                System.err.println(commandNumber + " ERROR: All nodes are unavailable");
            }
        } else {
            deleteWalletAsyncWithNodeFailure(userId, walletId, commandNumber, nodeDelay, nodeIndex, 0);
        }
    }

    /**
     * Processes a wallet deletation command, asynchronous.
     */
    private void deleteWalletAsyncWithNodeFailure(String userId, String walletId, Long commandNumber, int delay, int nodeIndex, int attemps) {
        if (attemps >= nodes.size()) {
            System.err.println(commandNumber + " ERROR: All nodes are unavailable");
            return;
        }
        int idx = nodeIndex + attemps;
        if (idx >= nodes.size()) {
            idx = idx - nodes.size();
        }
        final int idxFinal = idx;
        nodes.get(idx).deleteWalletAsync(userId, walletId, delay, new StreamObserver<DeleteWalletResponse>() {
            @Override
            public void onNext(DeleteWalletResponse response) {
                System.out.println("OK " + commandNumber);
            }

            @Override
            public void onError(Throwable t) {
                if (Status.fromThrowable(t).getCode() == UNAVAILABLE) {
                    System.err.println("Node " + (idxFinal) + " unavailable, trying next node...");
                    deleteWalletAsyncWithNodeFailure(userId, walletId, commandNumber, delay, nodeIndex, attemps + 1);
                } else {
                    System.err.println(commandNumber + " ERROR: " + t.getMessage());
                }
            }

            @Override
            public void onCompleted() {
            }
        });
    }

    /**
     * Processes a balance query command
     */
    private void balance(String[] split) {
        this.checkBalanceCommandArgs(split);

        Long commandNumber = this.commandCounter.incrementAndGet();

        String walletId = split[1];
        Integer nodeIndex = Integer.parseInt(split[2]);
        Integer nodeDelay = Integer.parseInt(split[3]);

        boolean success = false;
        for (int i = 0; i < nodes.size(); i++) {
            // Iterate through the nodes, to see all available
            int idx = nodeIndex + i;
            if (idx >= nodes.size()) {
                idx = idx - nodes.size();
            }
            try {
                ReadBalanceResponse response = nodes.get(idx).readBalance(walletId, nodeDelay);
                System.out.println("OK " + commandNumber);
                System.out.println(response.getBalance());
                success = true;
                break;
            } catch (StatusRuntimeException e) {
                if (e.getStatus().getCode() == UNAVAILABLE) {
                    System.err.println("Node " + (idx) + " unavailable, trying next node...");
                } else {
                    System.err.println(commandNumber + " ERROR: " + e.getStatus().getDescription());
                    return;
                }
            }
        }
        if (!success) {
            System.err.println(commandNumber + " ERROR: All nodes are unavailable");
        }
    }

    /**
     * Processes a wallet transfer command.
     */
    private void transfer(String[] split, boolean isBlocking) {
        this.checkTransferCommandArgs(split);

        Long commandNumber = this.commandCounter.incrementAndGet();

        String sourceUserId = split[1];
        String sourceWalletId = split[2];
        String destinationWalletId = split[3];
        Long amount = Long.parseLong(split[4]);
        Integer nodeIndex = Integer.parseInt(split[5]);
        Integer nodeDelay = Integer.parseInt(split[6]);

        if (isBlocking) {
            boolean success = false;
            for (int i = 0; i < nodes.size(); i++) {
                // Iterate through the nodes, to see all available
                int idx = nodeIndex + i;
                if (idx >= nodes.size()) {
                    idx = idx - nodes.size();
                }
                try {
                    nodes.get(idx).transfer(sourceUserId, sourceWalletId, destinationWalletId, amount, nodeDelay);
                    System.out.println("OK " + commandNumber);
                    success = true;
                    break;
                } catch (StatusRuntimeException e) {
                    if (e.getStatus().getCode() == UNAVAILABLE) {
                        System.err.println("Node " + (idx) + " unavailable, trying next node...");
                    } else {
                        System.err.println(commandNumber + " ERROR: " + e.getStatus().getDescription());
                        return;
                    }
                }
            }
            if (!success) {
                System.err.println(commandNumber + " ERROR: All nodes are unavailable");
            }
        } else {
            transferAsyncWithNodeFailure(sourceUserId, sourceWalletId, destinationWalletId, amount, commandNumber, nodeDelay, nodeIndex, 0);
        }
    }

    /**
     * Processes a transfer command, asynchronous.
     */
    private void transferAsyncWithNodeFailure(String sourceUserId, String sourceWalletId, String destinationWalletId, Long amount, Long commandNumber, int delay, int nodeIndex, int attemps) {
        if (attemps >= nodes.size()) {
            System.err.println(commandNumber + " ERROR: All nodes are unavailable");
            return;
        }
        int idx = nodeIndex + attemps;
        if (idx >= nodes.size()) {
            idx = idx - nodes.size();
        }
        final int idxFinal = idx;
        nodes.get(idx).transferAsync(sourceUserId, sourceWalletId, destinationWalletId, amount, delay, new StreamObserver<TransferResponse>() {
            @Override
            public void onNext(TransferResponse response) {
                System.out.println("OK " + commandNumber);
            }

            @Override
            public void onError(Throwable t) {
                if (Status.fromThrowable(t).getCode() == UNAVAILABLE) {
                    System.err.println("Node " + (idxFinal) + " unavailable, trying next node...");
                    transferAsyncWithNodeFailure(sourceUserId, sourceWalletId, destinationWalletId, amount, commandNumber, delay, nodeIndex, attemps + 1);
                } else {
                    System.err.println(commandNumber + " ERROR: " + t.getMessage());
                }
            }

            @Override
            public void onCompleted() {
            }
        });
    }

    /**
     * Requests and prints the blockchain state from a given node.
     */
    private void debugBlockchainState(String[] split) {
        this.checkDebugBlockchainStateArgs(split);

        Long commandNumber = this.commandCounter.incrementAndGet();

        Integer nodeIndex = Integer.parseInt(split[1]);

        boolean success = false;
        for (int i = 0; i < nodes.size(); i++) {
            // Iterate through the nodes, to see all available
            int idx = nodeIndex + i;
            if (idx >= nodes.size()) {
                idx = idx - nodes.size();
            }
            try {
                GetBlockchainStateResponse response = nodes.get(idx).getBlockchainState();
                System.out.println("OK " + commandNumber);
                System.out.println(response);
                success = true;
                break;
            } catch (StatusRuntimeException e) {
                if (e.getStatus().getCode() == UNAVAILABLE) {
                    System.err.println("Node " + (idx) + " unavailable, trying next node...");
                } else {
                System.err.println(commandNumber + " ERROR: " + e.getStatus().getDescription());
                return;
                }
            }
        }
        if (!success) {
            System.err.println(commandNumber + " ERROR: All nodes are unavailable");
        }
    }
    
    /**
     * Suspends execution for a given number of seconds.
     */
    private void pause(String[] split) {
        this.checkPauseArgs(split);

        Integer time;

        time = Integer.parseInt(split[1]);

        try {
            Thread.sleep(time * 1000);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    private void checkCreateCommandArgs(String[] split) {
        // C|c <user_id> <wallet_id> <node_index> <node_delay>
        if (split.length != 5) {
            throw new IllegalArgumentException("Expected 5 arguments, got " + split.length);
        }

        if (!ID_PATTERN.matcher(split[1]).matches()) {
            throw new IllegalArgumentException("Expected User ID to be composed of ASCII alphanumeric characters, got \"" + split[1] + "\"");
        }
        if (!names.contains(split[1])) {
            throw new IllegalArgumentException("Invalid User ID! Must be one of " + names);
        }

        if (!ID_PATTERN.matcher(split[2]).matches()) {
            throw new IllegalArgumentException("Expected Wallet ID to be composed of ASCII alphanumeric characters, got \"" + split[2] + "\"");
        }

        try {
            int nodeIndex = Integer.parseInt(split[3]);
            if (nodeIndex < 0 || nodeIndex >= this.nodes.size()) {
                throw new IllegalArgumentException("Node index must be between 0 and " + (this.nodes.size() - 1));
            }
            if (Integer.parseInt(split[4]) < 0) {
                throw new IllegalArgumentException("Node delay cannot be negative");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected initial balance, node number, and node delay to be integers");
        }
    }

    private void checkDeleteCommandArgs(String[] split) {
        // E|e <user_id> <wallet_id> <node_index> <node_delay>
        if (split.length != 5) {
            throw new IllegalArgumentException("Expected 5 arguments, got " + split.length);
        }

        if (!ID_PATTERN.matcher(split[1]).matches()) {
            throw new IllegalArgumentException("Expected User ID to be composed of ASCII alphanumeric characters, got \"" + split[1] + "\"");
        }
        if (!names.contains(split[1])) {
            throw new IllegalArgumentException("Invalid User ID! Must be one of " + names);
        }

        if (!ID_PATTERN.matcher(split[2]).matches()) {
            throw new IllegalArgumentException("Expected Wallet ID to be composed of ASCII alphanumeric characters, got \"" + split[2] + "\"");
        }

        try {
            int nodeIndex = Integer.parseInt(split[3]);
            if (nodeIndex < 0 || nodeIndex >= this.nodes.size()) {
                throw new IllegalArgumentException("Node index must be between 0 and " + (this.nodes.size() - 1));
            }
            if (Integer.parseInt(split[4]) < 0) {
                throw new IllegalArgumentException("Node delay cannot be negative");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected node number and node delay to be integers");
        }
    }

    private void checkBalanceCommandArgs(String[] split) {
        // S <wallet_id> <node_index> <node_delay>
        if (split.length != 4) {
            throw new IllegalArgumentException("Expected 4 arguments, got " + split.length);
        }

        if (!ID_PATTERN.matcher(split[1]).matches()) {
            throw new IllegalArgumentException("Expected Wallet ID to be composed of ASCII alphanumeric characters, got \"" + split[1] + "\"");
        }

        try {
            int nodeIndex = Integer.parseInt(split[2]);
            if (nodeIndex < 0 || nodeIndex >= this.nodes.size()) {
                throw new IllegalArgumentException("Node index must be between 0 and " + (this.nodes.size() - 1));
            }
            if (Integer.parseInt(split[3]) < 0) {
                throw new IllegalArgumentException("Node delay cannot be negative");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected node number and node delay to be integers");
        }
    }

    private void checkTransferCommandArgs(String[] split) {
        // T|t <source_user_id> <source_wallet_id> <destination_wallet_id> <amount> <node_index> <node_delay>
        if (split.length != 7) {
            throw new IllegalArgumentException("Expected 7 arguments, got " + split.length);
        }

        if (!ID_PATTERN.matcher(split[1]).matches()) {
            throw new IllegalArgumentException("Expected Source User ID to be composed of ASCII alphanumeric characters, got \"" + split[1] + "\"");
        }
        if (!names.contains(split[1])) {
            throw new IllegalArgumentException("Invalid Source User ID! Must be one of " + names);
        }

        if (!ID_PATTERN.matcher(split[2]).matches()) {
            throw new IllegalArgumentException("Expected Source Wallet ID to be composed of ASCII alphanumeric characters, got \"" + split[2] + "\"");
        }

        if (!ID_PATTERN.matcher(split[3]).matches()) {
            throw new IllegalArgumentException("Expected Destination Wallet ID to be composed of ASCII alphanumeric characters, got \"" + split[1] + "\"");
        }

        try {
            if (Long.parseLong(split[4]) < 0) {
                throw new IllegalArgumentException("Amount cannot be negative");
            }
            int nodeIndex = Integer.parseInt(split[5]);
            if (nodeIndex < 0 || nodeIndex >= this.nodes.size()) {
                throw new IllegalArgumentException("Node index must be between 0 and " + (this.nodes.size() - 1));
            }
            if (Integer.parseInt(split[6]) < 0) {
                throw new IllegalArgumentException("Node delay cannot be negative");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected amount, node number, and node delay to be integers");
        }
    }

    private void checkDebugBlockchainStateArgs(String[] split) {
        // B <node_index>
        if (split.length != 2) {
            throw new IllegalArgumentException("Expected 2 arguments, got " + split.length);
        }

        try {
            int nodeIndex = Integer.parseInt(split[1]);
            if (nodeIndex < 0 || nodeIndex >= this.nodes.size()) {
                throw new IllegalArgumentException("Node index must be between 0 and " + (this.nodes.size() - 1));
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected node index to be an integer");
        }
    }

    private void checkPauseArgs(String[] split) {
        // P <integer>
        if (split.length != 2) {
            throw new IllegalArgumentException("Expected 2 arguments, got " + split.length);
        }

        try {
            if (Integer.parseInt(split[1]) < 0) {
                throw new IllegalArgumentException("Pause time cannot be negative");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected pause time to be an integer");
        }
    }

    private static void printUsage() {
        System.err.println("Usage:\n" +
                "- C|c <user_id> <wallet_id> <node_index> <node_delay>\n" +
                "- E|e <user_id> <wallet_id> <node_index> <node_delay>\n" +
                "- S|s <wallet_id> <node_index> <node_delay>\n" +
                "- T|t <source_user_id> <source_wallet_id> <destination_wallet_id> <amount> <node_index> <node_delay>\n" +
                "- B <node_index>\n" +
                "- P <integer>\n" +
                "- X\n");
    }
}