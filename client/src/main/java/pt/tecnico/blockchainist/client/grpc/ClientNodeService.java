package pt.tecnico.blockchainist.client.grpc;

import com.google.protobuf.ByteString;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.stub.MetadataUtils;
import io.grpc.stub.StreamObserver;
import pt.tecnico.blockchainist.contract.*;
import pt.tecnico.blockchainist.node.util.CryptoUtils;
import static pt.tecnico.blockchainist.node.util.CryptoUtils.*;

import java.security.PrivateKey;

/**
 * Encapsulates the gRPC channel and stubs to a single node.
 * Signs every outgoing transaction with the user's private key (C.2).
 */
public class ClientNodeService {

    private final ManagedChannel channel;

    /** Blocking stub: each call blocks until the node replies. */
    private final NodeServiceGrpc.NodeServiceBlockingStub stub;

    /** Async stub: for non-blocking commands (c, e, t). */
    private final NodeServiceGrpc.NodeServiceStub async;

    private final String organization;

    static final Metadata.Key<String> DELAY_KEY =
        Metadata.Key.of("delay", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> SIGNER_ID_KEY =
        Metadata.Key.of("signer-id", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<byte[]> SIGNATURE_BIN_KEY =
        Metadata.Key.of("signature-bin", Metadata.BINARY_BYTE_MARSHALLER);

    public ClientNodeService(String host, int port, String organization) {
        this.organization = organization;
        this.channel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
        this.stub = NodeServiceGrpc.newBlockingStub(channel);
        this.async = NodeServiceGrpc.newStub(channel);
    }

    // -----------------------------
    // Helpers
    // -----------------------------

    /**
     * Builds metadata with delay only (read-only operations).
     */
    private Metadata delayMetadata(int delay) {
        Metadata metadata = new Metadata();
        metadata.put(DELAY_KEY, String.valueOf(delay));
        return metadata;
    }

    /**
     * Builds metadata with delay + transaction signature.
     */
    private Metadata delayAndSignatureMetadata(int delay, Transaction signedTx) {
        Metadata metadata = new Metadata();
        metadata.put(DELAY_KEY, String.valueOf(delay));
        if (signedTx.hasSignature()) {
            metadata.put(SIGNER_ID_KEY, signedTx.getSignature().getSignerId());
            metadata.put(SIGNATURE_BIN_KEY, signedTx.getSignature().getSignatureValue().toByteArray());
        }
        return metadata;
    }

    /**
     * Signs a transaction with the private key of the given userId.
     * Loads the key from resources/<userId>.priv on every call.
     */
    private Transaction signTransaction(Transaction tx, String userId) {
        try {
            PrivateKey privateKey = loadPrivateKey(userId + ".priv");
            byte[] sigBytes = sign(tx.toByteArray(), privateKey);
            //sigBytes[0] ^= 0xFF; Para testar a assinatura incorreta, corrompe se o primeiro byte
            Signature sig = Signature.newBuilder()
                .setSignerId(userId)
                .setSignatureValue(ByteString.copyFrom(sigBytes))
                .build();
            return tx.toBuilder().setSignature(sig).build();
        } catch (Exception e) {
            System.err.println("Error signing transaction for " + userId + ": " + e.getMessage());
            return tx;
        }
    }

    // -----------------------------
    // Blocking operations
    // -----------------------------

    /**
     * Requests the node to create a new wallet for the given user.
     */
    public CreateWalletResponse createWallet(String userId, String walletId, int delay) {
        Transaction tx = Transaction.newBuilder()
            .setCreateWallet(CreateWalletRequest.newBuilder()
                .setUserId(userId).setWalletId(walletId).build())
            .build();
        Transaction signed = signTransaction(tx, userId);
        return stub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayAndSignatureMetadata(delay, signed))).createWallet(signed.getCreateWallet());
    }

    /**
     * Requests the node to delete an existing wallet.
     */
    public DeleteWalletResponse deleteWallet(String userId, String walletId, int delay) {
        Transaction tx = Transaction.newBuilder()
            .setDeleteWallet(DeleteWalletRequest.newBuilder()
                .setUserId(userId).setWalletId(walletId).build())
            .build();
        Transaction signed = signTransaction(tx, userId);
        return stub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayAndSignatureMetadata(delay, signed))).deleteWallet(signed.getDeleteWallet());
    }

    /**
     * Requests a transfer from srcWalletId to dstWalletId.
     */
    public TransferResponse transfer(String srcUserId, String srcWalletId, String dstWalletId, long amount, int delay) {
        Transaction tx = Transaction.newBuilder()
            .setTransfer(TransferRequest.newBuilder()
                .setSrcUserId(srcUserId).setSrcWalletId(srcWalletId)
                .setDstWalletId(dstWalletId).setValue(amount).build())
            .build();
        Transaction signed = signTransaction(tx, srcUserId);
        return stub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayAndSignatureMetadata(delay, signed))).transfer(signed.getTransfer());
    }

    /**
     * Requests the current balance of the given wallet.
     * Read-only — no signature needed.
     */
    public ReadBalanceResponse readBalance(String walletId, int delay) {
        ReadBalanceRequest request = ReadBalanceRequest.newBuilder().setWalletId(walletId).build();
        return stub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayMetadata(delay))).readBalance(request);
    }

    /**
     * Requests the ordered list of transactions from the node's local blockchain.
     * Read-only — no signature needed.
     */
    public GetBlockchainStateResponse getBlockchainState() {
        return stub.getBlockchainState(GetBlockchainStateRequest.newBuilder().build());
    }

    // -----------------------------
    // Async operations
    // -----------------------------

    /**
     * Creates a wallet asynchronously.
     */
    public void createWalletAsync(String userId, String walletId, int delay, StreamObserver<CreateWalletResponse> observer) {
        Transaction tx = Transaction.newBuilder()
            .setCreateWallet(CreateWalletRequest.newBuilder()
                .setUserId(userId).setWalletId(walletId).build())
            .build();
        Transaction signed = signTransaction(tx, userId);
        async.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayAndSignatureMetadata(delay, signed))).createWallet(signed.getCreateWallet(), observer);
    }

    /**
     * Deletes a wallet asynchronously.
     */
    public void deleteWalletAsync(String userId, String walletId, int delay, StreamObserver<DeleteWalletResponse> observer) {
        Transaction tx = Transaction.newBuilder()
            .setDeleteWallet(DeleteWalletRequest.newBuilder()
                .setUserId(userId).setWalletId(walletId).build())
            .build();
        Transaction signed = signTransaction(tx, userId);
        async.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayAndSignatureMetadata(delay, signed))).deleteWallet(signed.getDeleteWallet(), observer);
    }

    /**
     * Requests a transfer asynchronously.
     */
    public void transferAsync(String srcUserId, String srcWalletId, String dstWalletId, long amount, int delay, StreamObserver<TransferResponse> observer) {
        Transaction tx = Transaction.newBuilder()
            .setTransfer(TransferRequest.newBuilder()
                .setSrcUserId(srcUserId).setSrcWalletId(srcWalletId)
                .setDstWalletId(dstWalletId).setValue(amount).build())
            .build();
        Transaction signed = signTransaction(tx, srcUserId);
        async.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(delayAndSignatureMetadata(delay, signed))).transfer(signed.getTransfer(), observer);
    }

    /**
     * Shuts down the gRPC channel to this node.
     */
    public void shutdown() {
        channel.shutdown();
    }
}