package pt.tecnico.blockchainist.node;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Context;
import io.grpc.Contexts;

public class Delay implements ServerInterceptor {

  /* Ensuring that the name of the header key tis the header key used by the sender */
  static final Metadata.Key<String> DELAY_KEY = Metadata.Key.of("delay", Metadata.ASCII_STRING_MARSHALLER);
  public static final Context.Key<Integer> DELAY_CONTEXT_KEY = Context.key("delayContextKey");

  @Override
  public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
      ServerCall<ReqT, RespT> call,
      final Metadata requestHeaders,
      ServerCallHandler<ReqT, RespT> next) {
        
        String headerValue = requestHeaders.get(DELAY_KEY);

      if (headerValue != null) {
        Context context = Context.current().withValue(DELAY_CONTEXT_KEY, Integer.parseInt(headerValue));
        return Contexts.interceptCall(context, call, requestHeaders, next);
      }
      return next.startCall(call, requestHeaders);
  }
}