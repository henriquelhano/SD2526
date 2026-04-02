package pt.tecnico.blockchainist.sequencer;

import io.grpc.Server;
import io.grpc.ServerBuilder;

public class SequencerMain {

    public static void main(String[] args) throws Exception {
        
        final int default_n = 4;
        final long default_tMs = 5L;
        // Check arguments
        if (args.length < 1 || args.length == 2 || args.length > 3) {
            System.err.println("Usage: mvn exec:java -Dexec.args=\"<port> <N> <T_s>\"");
            return;
        }

        int port = Integer.parseInt(args[0]);
        int n;        
        long tMs;
        // If sequencer has three arguments
        if (args.length == 3) {
            n = Integer.parseInt(args[1]);
            tMs = Long.parseLong(args[2]);
        } else {
            n = default_n;
            tMs = default_tMs;
        }
        // Convert into ms
        tMs = tMs * 1000;
        // Start gRPC server
        SequencerServiceImpl service = new SequencerServiceImpl(n, tMs);
        Server server = ServerBuilder.forPort(port).addService(service).build().start();
        service.startTimer(); // Start the timer for closing blocks

        System.out.println("Sequencer started on port " + port);

        // register an shutdown hook to stop the server gracefully
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.err.println("Shutting down sequencer...");
            server.shutdown();
        }));

        // Blocks until the server is terminated
        server.awaitTermination();
    }
}