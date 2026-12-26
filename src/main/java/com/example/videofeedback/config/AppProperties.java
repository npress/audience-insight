package com.example.videofeedback.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Ai ai = new Ai();
    private final Publish publish = new Publish();
    private final OAuth oauth = new OAuth();
    private final Security security = new Security();
    private final Analysis analysis = new Analysis();
    private final Queues queues = new Queues();
    private final Demo demo = new Demo();

    public Ai getAi() {
        return ai;
    }

    public Publish getPublish() {
        return publish;
    }

    public OAuth getOauth() {
        return oauth;
    }

    public Security getSecurity() {
        return security;
    }

    public Analysis getAnalysis() {
        return analysis;
    }

    public Queues getQueues() {
        return queues;
    }

    public Demo getDemo() {
        return demo;
    }

    public static class Ai {
        private AiProvider provider = AiProvider.AUTO;
        private double minTriageConfidence = 0.55;
        private double minExtractionConfidence = 0.50;
        private double minAccuracyConfidence = 0.65;

        public AiProvider getProvider() {
            return provider;
        }

        public void setProvider(AiProvider provider) {
            this.provider = provider;
        }

        public double getMinTriageConfidence() {
            return minTriageConfidence;
        }

        public void setMinTriageConfidence(double minTriageConfidence) {
            this.minTriageConfidence = minTriageConfidence;
        }

        public double getMinExtractionConfidence() {
            return minExtractionConfidence;
        }

        public void setMinExtractionConfidence(double minExtractionConfidence) {
            this.minExtractionConfidence = minExtractionConfidence;
        }

        public double getMinAccuracyConfidence() {
            return minAccuracyConfidence;
        }

        public void setMinAccuracyConfidence(double minAccuracyConfidence) {
            this.minAccuracyConfidence = minAccuracyConfidence;
        }
    }

    public static class Publish {
        private boolean enabled = true;
        private boolean runOnStartup = false;
        private Duration interval = Duration.ofHours(4);
        private final Youtube youtube = new Youtube();

        public Youtube getYoutube() {
            return youtube;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isRunOnStartup() {
            return runOnStartup;
        }

        public void setRunOnStartup(boolean runOnStartup) {
            this.runOnStartup = runOnStartup;
        }

        public Duration getInterval() {
            return interval;
        }

        public void setInterval(Duration interval) {
            this.interval = interval;
        }

        /** YouTube Data API publishing. When enabled it replaces the local logging publisher. */
        public static class Youtube {
            private boolean enabled = false;
            private String apiBaseUrl = "https://www.googleapis.com/youtube/v3";

            public boolean isEnabled() {
                return enabled;
            }

            public void setEnabled(boolean enabled) {
                this.enabled = enabled;
            }

            public String getApiBaseUrl() {
                return apiBaseUrl;
            }

            public void setApiBaseUrl(String apiBaseUrl) {
                this.apiBaseUrl = apiBaseUrl;
            }
        }
    }

    /**
     * Per-platform OAuth application settings. Users authorize each channel separately; the
     * application only persists an encrypted refresh token keyed by the application channel id.
     */
    public static class OAuth {
        private String encryptionKey = "";
        private Duration stateTtl = Duration.ofMinutes(10);
        private final Youtube youtube = new Youtube();

        public String getEncryptionKey() {
            return encryptionKey;
        }

        public void setEncryptionKey(String encryptionKey) {
            this.encryptionKey = encryptionKey;
        }

        public Duration getStateTtl() {
            return stateTtl;
        }

        public void setStateTtl(Duration stateTtl) {
            this.stateTtl = stateTtl;
        }

        public Youtube getYoutube() {
            return youtube;
        }

        public static class Youtube {
            private String clientId = "";
            private String clientSecret = "";
            private String redirectUri = "http://localhost:8080/api/oauth/youtube/callback";
            private String authorizationUri = "https://accounts.google.com/o/oauth2/v2/auth";
            private String tokenUri = "https://oauth2.googleapis.com/token";
            private List<String> scopes = List.of(
                    "https://www.googleapis.com/auth/youtube.force-ssl");

            public String getClientId() {
                return clientId;
            }

            public void setClientId(String clientId) {
                this.clientId = clientId;
            }

            public String getClientSecret() {
                return clientSecret;
            }

            public void setClientSecret(String clientSecret) {
                this.clientSecret = clientSecret;
            }

            public String getRedirectUri() {
                return redirectUri;
            }

            public void setRedirectUri(String redirectUri) {
                this.redirectUri = redirectUri;
            }

            public String getAuthorizationUri() {
                return authorizationUri;
            }

            public void setAuthorizationUri(String authorizationUri) {
                this.authorizationUri = authorizationUri;
            }

            public String getTokenUri() {
                return tokenUri;
            }

            public void setTokenUri(String tokenUri) {
                this.tokenUri = tokenUri;
            }

            public List<String> getScopes() {
                return scopes;
            }

            public void setScopes(List<String> scopes) {
                this.scopes = scopes;
            }
        }
    }

    /** Operator login for the HTTP API. Social-platform tokens are handled separately per channel. */
    public static class Security {
        private boolean enabled = true;
        private String username = "operator";
        private String password = "";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }

    public static class Analysis {
        private boolean enabled = true;
        private boolean runOnStartup = false;
        private Duration interval = Duration.ofMinutes(15);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isRunOnStartup() {
            return runOnStartup;
        }

        public void setRunOnStartup(boolean runOnStartup) {
            this.runOnStartup = runOnStartup;
        }

        public Duration getInterval() {
            return interval;
        }

        public void setInterval(Duration interval) {
            this.interval = interval;
        }
    }

    public static class Demo {
        private boolean seed = false;

        public boolean isSeed() {
            return seed;
        }

        public void setSeed(boolean seed) {
            this.seed = seed;
        }
    }

    /**
     * RabbitMQ routing settings. A channel starts on the shared evaluation/action queues; the
     * traffic advisor can promote it to dedicated queues and later fold it back.
     */
    public static class Queues {
        private boolean enabled = true;
        private Duration rebalanceInterval = Duration.ofMinutes(5);
        private int promoteThreshold = 25;
        private int demoteThreshold = 5;
        private Duration trafficWindow = Duration.ofMinutes(15);

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Duration getRebalanceInterval() {
            return rebalanceInterval;
        }

        public void setRebalanceInterval(Duration rebalanceInterval) {
            this.rebalanceInterval = rebalanceInterval;
        }

        public int getPromoteThreshold() {
            return promoteThreshold;
        }

        public void setPromoteThreshold(int promoteThreshold) {
            this.promoteThreshold = promoteThreshold;
        }

        public int getDemoteThreshold() {
            return demoteThreshold;
        }

        public void setDemoteThreshold(int demoteThreshold) {
            this.demoteThreshold = demoteThreshold;
        }

        public Duration getTrafficWindow() {
            return trafficWindow;
        }

        public void setTrafficWindow(Duration trafficWindow) {
            this.trafficWindow = trafficWindow;
        }
    }
}
