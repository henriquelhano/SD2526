package pt.tecnico.blockchainist.sequencer;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import pt.tecnico.blockchainist.contract.*;
import pt.tecnico.blockchainist.node.util.CryptoUtils;
import static pt.tecnico.blockchainist.node.util.CryptoUtils.*;


import java.util.ArrayList;
import java.util.List;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.google.protobuf.ByteString;

import java.security.PrivateKey;

/**
 * Sequencer service implementation.
 */

public class SequencerServiceImpl extends SequencerServiceGrpc.SequencerServiceImplBase {

    /**
     * Set flag to True to print debug messages
     * The flag can be set using the -Debug command line option
     */
    private static final boolean DEBUG_FLAG = System.getProperty("debug") != null;

    private final List<Transaction> log = new ArrayList<>();
    private final List<Block> blockchain = new ArrayList<>();
    private int nextBlockNumber = 1;
    private final int N;
    private long lastBlockCloseTimeMs = System.currentTimeMillis();
    private final long T;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    /** Private key used to sign blocks. */
    private final PrivateKey privateKey;

    public SequencerServiceImpl(int n, long tMs) {
        this.N = n;
        this.T = tMs;
        PrivateKey key = null;
        try {
            key = loadPrivateKey("Seq.priv");
            System.err.println("Sequencer private key loaded successfully.");
        } catch (Exception e) {
            System.err.println("Warning: could not load sequencer private key: " + e.getMessage());
        }
        this.privateKey = key;
    }

    public void startTimer() {
        scheduler.scheduleAtFixedRate(this::timerCloseBlock, 100, 100, TimeUnit.MILLISECONDS);
    }

    private synchronized void timerCloseBlock() {
        long now = System.currentTimeMillis();
        if (!log.isEmpty() && now - lastBlockCloseTimeMs >= T) {
            closeBlock();
        }
    }
    /**
     * Receives a transaction and adds to the log
     */
    @Override
    public synchronized void broadcast(BroadcastRequest request, StreamObserver<BroadcastResponse> responseObserver) {

        log.add(request.getTransaction());

        if (log.size() == 1) {
            lastBlockCloseTimeMs = System.currentTimeMillis();
        }

        if (log.size() >= N) {
            closeBlock();
        }

        if (DEBUG_FLAG) {
            System.err.println("Broadcast: assigned seq=" + nextBlockNumber);
        }
        int blockNumber;
        if (log.isEmpty()) {
            blockNumber = nextBlockNumber - 1;
        } else {
            blockNumber = nextBlockNumber;
        }

        // Return the sequence number so the node knows up to where to deliver
        BroadcastResponse resp = BroadcastResponse.newBuilder().setSequenceNumber(blockNumber).build();

        responseObserver.onNext(resp);
        responseObserver.onCompleted();
    }

    /**
     * Delivers to node the block with the determined indentifier number
     */
    public synchronized void deliverBlock(DeliverBlockRequest request, StreamObserver<DeliverBlockResponse> responseObserver) {
        int seq = request.getBlockNumber();
        if (DEBUG_FLAG) {
            System.err.println("DeliverBlock requested: " + seq);
        }

        if (seq < 1) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Sequence number must be >= 1").asRuntimeException());
            return;
        }

        int idx = seq - 1;

        if (idx >= blockchain.size()) {
            responseObserver.onError(Status.NOT_FOUND.withDescription("Block not available yet: " + seq).asRuntimeException());
            return;
        }

        if (DEBUG_FLAG) {
            System.err.println("Delivering block: " + seq);
        }

        // Return the block at the requested sequence number
        DeliverBlockResponse resp = DeliverBlockResponse.newBuilder().setBlock(blockchain.get(idx)).build();

        responseObserver.onNext(resp);
        responseObserver.onCompleted();
    }
    /**
     * Closes the block and adds to blockchain
     */
    private synchronized void closeBlock() {

        if (log.isEmpty()) {
            return;
        }

        if (log.size() > 0) {
            Block block = Block.newBuilder().setBlockNumber(nextBlockNumber).addAllTransactions(log).build();
            block = signBlock(block);
            blockchain.add(block);
            log.clear();
            nextBlockNumber++;

            lastBlockCloseTimeMs = System.currentTimeMillis();
        }
        System.err.println("Closed block #" + (nextBlockNumber - 1) + " at " + System.currentTimeMillis() + " with " + blockchain.get(blockchain.size() - 1).getTransactionsCount() + " transactions");
    }

    /**
     * Signs a block with the sequencer's private key.
     * The signature is computed over the block content without the signature field.
     */
    private Block signBlock(Block block) {
        if (privateKey == null) {
            System.err.println("Warning: no private key available, block will not be signed.");
            return block;
        }
        try {
            byte[] blockBytes = block.toByteArray();
            byte[] signatureBytes = sign(blockBytes, privateKey);
 
            Signature sig = Signature.newBuilder()
                .setSignerId("sequencer")
                .setSignatureValue(ByteString.copyFrom(signatureBytes))
                .build();
            return block.toBuilder().setSignature(sig).build();
        } catch (Exception e) {
            System.err.println("Error signing block: " + e.getMessage());
            return block;
        }
    }

}