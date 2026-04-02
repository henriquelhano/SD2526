package pt.tecnico.blockchainist.node.grpc;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import pt.tecnico.blockchainist.contract.*;


/**
 * Node service for the Sequencer's gRPC service.
 * Provides methods to broadcast transactions and receive deliveries from the Sequencer.
 */

public class NodeSequencerService {

    private final ManagedChannel channel;
    private final SequencerServiceGrpc.SequencerServiceBlockingStub stub;

    public NodeSequencerService(String sequencerAddress) {
        this.channel = ManagedChannelBuilder.forTarget(sequencerAddress).usePlaintext().build();
        this.stub = SequencerServiceGrpc.newBlockingStub(channel);
    }

    public BroadcastResponse broadcast(Transaction tx) {
        BroadcastRequest req = BroadcastRequest.newBuilder().setTransaction(tx).build();
        return stub.broadcast(req);
    }

    public DeliverBlockResponse deliverBlock(int seq) {
        DeliverBlockRequest req = DeliverBlockRequest.newBuilder().setBlockNumber(seq).build();
        return stub.deliverBlock(req);
    }

    public void shutdown() {
        channel.shutdown();
    }
}