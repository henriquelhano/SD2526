package pt.tecnico.blockchainist.node;

import io.grpc.*;

/**
 * gRPC server interceptor that extracts the transaction signature
 * from incoming request metadata and stores it in the gRPC context,
 * so NodeServiceImpl can read it during request processing.
 */
public class SignatureServerInterceptor implements ServerInterceptor {

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {

        String signerId = headers.get(NodeServiceImpl.SIGNER_ID_KEY);
        byte[] sigBytes = headers.get(NodeServiceImpl.SIGNATURE_BIN_KEY);

        Context ctx = Context.current();
        if (signerId != null) {
            ctx = ctx.withValue(NodeServiceImpl.SIGNER_ID_CTX, signerId);
        }
        if (sigBytes != null) {
            ctx = ctx.withValue(NodeServiceImpl.SIGNATURE_CTX, sigBytes);
        }

        return Contexts.interceptCall(ctx, call, headers, next);
    }
}
