package me.bottdev.example.tool;

import me.bottdev.meshdi.api.BeanLifecycleEventType;
import me.bottdev.meshdi.api.BeanRelation;
import me.bottdev.meshdi.api.InitializationStrategy;
import me.bottdev.meshdi.api.annotations.Component;
import me.bottdev.meshdi.api.annotations.Dependency;
import me.bottdev.meshdi.api.annotations.OnLifecycleEvent;
import me.bottdev.example.root.RootModule;
import me.bottdev.meshdi.moduleit.api.annotations.Module;
import okhttp3.*;

import java.io.IOException;

@Component(init = InitializationStrategy.EAGER)
@Module(id = "tool")
public class ToolModule {

    private final RootModule rootModule;
    private final OkHttpClient client;

    public ToolModule(
            @Dependency(relation = BeanRelation.EXTERNAL) RootModule rootModule
    ) {
        this.rootModule = rootModule;
        this.client = new OkHttpClient();
    }

    @OnLifecycleEvent(BeanLifecycleEventType.POST_CONSTRUCT)
    public void onStart() {
        System.out.println("TOOL MODULE IS STARTED SUCCESSFULLY!");
        rootModule.doSomething();
        request();
    }

    private void request() {
        String url = "https://publicobject.com/helloworld.txt";
        Request request = new Request.Builder()
                .url(url)
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Request to the server was not successfull: " +
                        response.code() + " " + response.message());
            }

            System.out.println("Server: " + response.header("Server"));
            System.out.println(response.body().string());

        } catch (IOException ex) {
            System.out.println("Failed to request: " + url);

        }

    }

    @OnLifecycleEvent(BeanLifecycleEventType.PRE_DESTROY)
    public void onStop() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
        System.out.println("TOOL MODULE IS STOPPED SUCCESSFULLY!");
    }

}
