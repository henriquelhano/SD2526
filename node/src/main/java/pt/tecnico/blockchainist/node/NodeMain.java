package pt.tecnico.blockchainist.node;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;
import pt.tecnico.blockchainist.node.domain.NodeState;
import pt.tecnico.blockchainist.node.grpc.NodeSequencerService;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;

public class NodeMain {

    public static void main(String[] args) throws Exception {

        System.out.println(NodeMain.class.getSimpleName());

        if (args.length < 3) {
            System.err.println("Argument(s) missing!");
            System.err.println("Usage: mvn exec:java -Dexec.args=\"<port> <organization> <sequencerHost:sequencerPort>\"");
            return;
        }

        int port = Integer.parseInt(args[0]);
        String organization = args[1];
        String sequencerAddress = args[2];

        // C.1: enforce only one node per organization using a file lock
        File lockFile = new File(System.getProperty("java.io.tmpdir"), "blockchainist-" + organization + ".lock");
        RandomAccessFile raf = new RandomAccessFile(lockFile, "rw");
        FileLock lock = raf.getChannel().tryLock();
        if (lock == null) {
            System.err.println("ERROR: A node for organization " + organization + " is already running.");
            raf.close();
            return;
        }
        // Lock is held until JVM exits
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                lock.release();
                raf.close();
                lockFile.delete();
            } catch (Exception e) {
                // ignore on shutdown
            }
        }));

        System.out.println("Starting node on port " + port + " (org: " + organization + ")");
        System.out.println("Connecting to sequencer at " + sequencerAddress);

        NodeSequencerService sequencer = new NodeSequencerService(sequencerAddress);
        NodeState state = new NodeState();
        NodeServiceImpl service = new NodeServiceImpl(state, sequencer, organization);
        service.syncWithSequencer();

        // Thread that synchronizes with sequencer to keep node state updated
        Thread syncThread = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    service.syncWithSequencer();
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        syncThread.setDaemon(true);
        syncThread.start();

        Server server = ServerBuilder.forPort(port)
            .addService(ServerInterceptors.intercept(service,
                new Delay(),
                new SignatureServerInterceptor()))
            .build();

        server.start();
        System.out.println("Node server started on port " + port);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.err.println("Shutting down node server...");
            server.shutdown();
            sequencer.shutdown();
        }));

        server.awaitTermination();
    }
}