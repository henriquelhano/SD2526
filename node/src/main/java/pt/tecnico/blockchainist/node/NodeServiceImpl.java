package pt.tecnico.blockchainist.node;
 
import io.grpc.Context;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import pt.tecnico.blockchainist.contract.*;
import pt.tecnico.blockchainist.node.domain.NodeState;
import pt.tecnico.blockchainist.node.grpc.NodeSequencerService;
import static pt.tecnico.blockchainist.node.util.CryptoUtils.*;
 
import static io.grpc.Status.Code.NOT_FOUND;
 
import java.security.PublicKey;
import java.util.List;
import java.util.Map;
 
public class NodeServiceImpl extends NodeServiceGrpc.NodeServiceImplBase {
 
    /** Set flag to True to print debug messages. */
    private static final boolean DEBUG_FLAG = System.getProperty("debug") != null;
 
    private final NodeState state;
    private final NodeSequencerService sequencer;
    private final String organization;
 
    /** Public key of the sequencer, used to verify block signatures. */
    private final PublicKey sequencerPublicKey;
 
    /** Metadata keys to read signature sent by the client. */
    static final Metadata.Key<String> SIGNER_ID_KEY =
        Metadata.Key.of("signer-id", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<byte[]> SIGNATURE_BIN_KEY =
        Metadata.Key.of("signature-bin", Metadata.BINARY_BYTE_MARSHALLER);
 
    /** Context keys populated by the SignatureServerInterceptor. */
    static final Context.Key<String> SIGNER_ID_CTX = Context.key("signer-id");
    static final Context.Key<byte[]> SIGNATURE_CTX = Context.key("signature-bin");
 
    private static final Map<String, String> USER_ORGANIZATION = Map.of(
        "BC",      "OrgA",
        "Alice",   "OrgA",
        "Bob",     "OrgA",
        "Charlie", "OrgA",
        "David",   "OrgB",
        "Emma",    "OrgB",
        "Fred",    "OrgB",
        "Ginger",  "OrgC",
        "Henry",   "OrgC",
        "Iris",    "OrgC"
    );
 
    /**
     * Sequence number of the next block to be delivered and applied.
     * Represents the node's progress cursor in the Sequencer's global log.
     */
    private int nextToDeliver = 1;
 
    /**
     * Builds service with local state, Sequencer's stub, and organization name.
     */
    public NodeServiceImpl(NodeState state, NodeSequencerService sequencer, String organization) {
        this.state = state;
        this.sequencer = sequencer;
        this.organization = organization;
 
        PublicKey key = null;
        try {
            key = loadPublicKey("seq/Seq.pub");
            System.err.println("Sequencer public key loaded successfully.");
        } catch (Exception e) {
            System.err.println("Warning: could not load sequencer public key: " + e.getMessage());
        }
        this.sequencerPublicKey = key;
    }
 
    private void applyDelay() {
        int delay = Delay.DELAY_CONTEXT_KEY.get();
        if (delay > 0) {
            try {
                Thread.sleep(delay * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
 
    /**
     * Checks whether a user belongs to this node's organization.
     * Returns false if the userId is unknown.
     */
    private boolean isUserInOrganization(String userId) {
        String userOrg = USER_ORGANIZATION.get(userId);
        return userOrg != null && userOrg.equals(organization);
    }
 
    /**
     * Verifies the digital signature of an incoming request (C.2).
     */
    private boolean verifyRequestSignature(String expectedUserId, byte[] txBytes) {
        String signerId = SIGNER_ID_CTX.get();
        byte[] sigBytes = SIGNATURE_CTX.get();
 
        if (signerId == null || sigBytes == null) {
            System.err.println("Missing signature metadata from client.");
            return false;
        }
        if (!signerId.equals(expectedUserId)) {
            System.err.println("Signer mismatch: expected=" + expectedUserId + " got=" + signerId);
            return false;
        }
        try {
            PublicKey publicKey = loadPublicKey(expectedUserId + ".pub");
            boolean valid = verify(txBytes, sigBytes, publicKey);
            if (!valid) {
                System.err.println("Invalid signature from user: " + expectedUserId);
            }
            return valid;
        } catch (Exception e) {
            System.err.println("Error verifying signature for " + expectedUserId + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Creates a new wallet. 
     * Broadcast to sequencer, waits for block delivery, then responds to client.
     */
    @Override
    public void createWallet(CreateWalletRequest request, StreamObserver<CreateWalletResponse> responseObserver) {
        if (!isUserInOrganization(request.getUserId())) {
            responseObserver.onError(Status.PERMISSION_DENIED.withDescription("User does not belong to this organization").asRuntimeException());
            return;
        }
        applyDelay();
        if (DEBUG_FLAG) {
            System.err.println("Received createWallet request: " + request.getUserId() + ", " + request.getWalletId());
        }

        Transaction tx = Transaction.newBuilder().setCreateWallet(CreateWalletRequest.newBuilder().setUserId(request.getUserId()).setWalletId(request.getWalletId()).build()).build();

        if (!verifyRequestSignature(request.getUserId(), tx.toByteArray())) {
            responseObserver.onError(Status.UNAUTHENTICATED.withDescription("Invalid or missing signature").asRuntimeException());
            return;
        }

        try {
            int block = sequencer.broadcast(tx).getSequenceNumber();
            waitForBlock(block);
            
            String failure = state.getFailureMessage(tx);
            if (failure != null) {
                responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(failure).asRuntimeException());
                return;
            }
            
            responseObserver.onNext(CreateWalletResponse.newBuilder().build());
            responseObserver.onCompleted();
        } catch (RuntimeException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    /**
     * Deletes a wallet. 
     * Broadcast to sequencer, waits for block delivery, then responds to client.
     */
    @Override
    public void deleteWallet(DeleteWalletRequest request, StreamObserver<DeleteWalletResponse> responseObserver) {
        if (!isUserInOrganization(request.getUserId())) {
            responseObserver.onError(Status.PERMISSION_DENIED.withDescription("User does not belong to this organization").asRuntimeException());
            return;
        }
        applyDelay();
        if (DEBUG_FLAG) {
            System.err.println("Received deleteWallet request: " + request.getUserId() + ", " + request.getWalletId());
        }
        
        Transaction tx = Transaction.newBuilder().setDeleteWallet(DeleteWalletRequest.newBuilder().setUserId(request.getUserId()).setWalletId(request.getWalletId()).build()).build();

        if (!verifyRequestSignature(request.getUserId(), tx.toByteArray())) {
            responseObserver.onError(Status.UNAUTHENTICATED.withDescription("Invalid or missing signature").asRuntimeException());
            return;
        }

        try {
            int block = sequencer.broadcast(tx).getSequenceNumber();
            waitForBlock(block);
            
            String failure = state.getFailureMessage(tx);
            if (failure != null) {
                responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(failure).asRuntimeException());
                return;
            }

            responseObserver.onNext(DeleteWalletResponse.newBuilder().build());
            responseObserver.onCompleted();
        } catch (RuntimeException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    /**
     * Transfers an amount from a source wallet to a destination wallet.
     * - If the transfer is optimizable (same organization, no pending ops on involved wallets),
     *   it is applied locally first, the client is notified immediately, and then
     *   broadcast to the sequencer.
     * - If not optimizable, it falls back to the standard path: broadcast first,
     *   wait for block delivery, then respond to the client.
     */
    @Override
    public void transfer(TransferRequest request, StreamObserver<TransferResponse> responseObserver) {
        if (!isUserInOrganization(request.getSrcUserId())) {
            responseObserver.onError(Status.PERMISSION_DENIED.withDescription("User does not belong to this organization").asRuntimeException());
            return;
        }
        applyDelay();
        if (DEBUG_FLAG) {
            System.err.println("Received transfer request: " + request.getSrcUserId() + ", " + request.getSrcWalletId() + " -> " + request.getDstWalletId() + ": " + request.getValue());
        }

        Transaction tx = Transaction.newBuilder().setTransfer(TransferRequest.newBuilder().setSrcUserId(request.getSrcUserId()).setSrcWalletId(request.getSrcWalletId()).setDstWalletId(request.getDstWalletId()).setValue(request.getValue()).build()).build();

        if (!verifyRequestSignature(request.getSrcUserId(), tx.toByteArray())) {
            responseObserver.onError(Status.UNAUTHENTICATED.withDescription("Invalid or missing signature").asRuntimeException());
            return;
        }

        String srcWalletId = request.getSrcWalletId();
        String dstWalletId = request.getDstWalletId();
        // A transfer is optimizable if both users belong to the same organization and neither wallet is pending in a local transfer
        boolean optimizable = isUserInOrganization(request.getSrcUserId()) && isUserInOrganization(state.getWalletOwner(request.getDstWalletId())) && state.isOptimizable(srcWalletId, dstWalletId);
        if (optimizable) {
            // Execute locally, respond immediately, then broadcast
            try {
                state.applyTransferLocally(tx);
            } catch (RuntimeException e) {
                // Validation failed locally — error to client, no broadcast
                responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
                return;
            }

            // Respond OK to client immediately
            responseObserver.onNext(TransferResponse.newBuilder().build());
            responseObserver.onCompleted();

            // Broadcast in background
            try {
                sequencer.broadcast(tx);
            } catch (RuntimeException e) {
            
            } 

        } else {
            // Non-optimizable path: broadcast first, wait for block, respond to client
            try {
                int block = sequencer.broadcast(tx).getSequenceNumber();
                waitForBlock(block);

                String failure = state.getFailureMessage(tx);
                if (failure != null) {
                    responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(failure).asRuntimeException());
                    return;
                }

                responseObserver.onNext(TransferResponse.newBuilder().build());
                responseObserver.onCompleted();
            } catch (RuntimeException e) {
                responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
            }
        }
    }

    /**
     * Reads the balance of a wallet.
     */
    @Override
    public void readBalance(ReadBalanceRequest request, StreamObserver<ReadBalanceResponse> responseObserver) {
        applyDelay();
        if (DEBUG_FLAG) {
            System.err.println("Received readBalance request: " + request.getWalletId());
        }
        try {
            long balance = state.readBalance(request.getWalletId());
            responseObserver.onNext(ReadBalanceResponse.newBuilder().setBalance(balance).build());
            responseObserver.onCompleted();
        } catch (RuntimeException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    /**
     * Returns the current blockchain state as a list of transactions.
     */
    @Override
    public void getBlockchainState(GetBlockchainStateRequest request, StreamObserver<GetBlockchainStateResponse> responseObserver) {
        if (DEBUG_FLAG) {
            System.err.println("Received getBlockchainState request");
        }
        try {
            List<Transaction> txs = state.getBlockchainState();
            responseObserver.onNext(GetBlockchainStateResponse.newBuilder().addAllTransactions(txs).build());
            responseObserver.onCompleted();
        } catch (RuntimeException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException());
        }
    }

    // -----------------------------
    // Helpers
    // -----------------------------

    /**
     * Waits until the sync thread has applied all blocks up to targetBlock.
     */
    private synchronized void waitForBlock(int targetBlock) {
        while (nextToDeliver <= targetBlock) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * Verifies the digital signature of a block produced by the sequencer.
     */
    private boolean verifyBlockSignature(Block block) {
        if (sequencerPublicKey == null) {
            System.err.println("Warning: sequencer public key not loaded, skipping block signature verification.");
            return true;
        }
        if (!block.hasSignature()) {
            System.err.println("Block #" + block.getBlockNumber() + " has no signature.");
            return false;
        }
        try {
            byte[] blockBytes = block.toBuilder().clearSignature().build().toByteArray();
            boolean valid = verify(blockBytes, block.getSignature().getSignatureValue().toByteArray(),sequencerPublicKey);
            if (!valid) {
                System.err.println("Invalid signature on block #" + block.getBlockNumber());
            }
            return valid;
        } catch (Exception e) {
            System.err.println("Error verifying block signature: " + e.getMessage());
            return false;
        }
    }

    /** 
     * Synchronizes the current node state with the sequencer.
     * Called every 100ms by NodeMain.
     */
    public synchronized void syncWithSequencer() {
        while (true) {
            try {
                Block block = sequencer.deliverBlock(nextToDeliver).getBlock();
                if (!verifyBlockSignature(block)) {
                    break;
                }
                state.apply(block);
                nextToDeliver++;
                notifyAll();
                if (DEBUG_FLAG) {
                    System.err.println("Sync: applied block #" + (nextToDeliver - 1));
                }
            } catch (StatusRuntimeException e) {
                if (e.getStatus().getCode() == NOT_FOUND) {
                    break; 
                }
                break;
            }
        }
    }
}