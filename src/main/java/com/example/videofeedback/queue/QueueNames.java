package com.example.videofeedback.queue;

/** RabbitMQ names. Queue names include the stage and, for dedicated queues, the channel id. */
public final class QueueNames {

    public static final String EVALUATION_EXCHANGE = "comments.evaluation.exchange";
    public static final String ACTION_EXCHANGE = "comments.action.exchange";
    public static final String DEAD_LETTER_EXCHANGE = "comments.dead-letter.exchange";
    public static final String DEAD_LETTER_QUEUE = "comments.dead-letter";

    public static final String SHARED_EVALUATION = "comments.evaluation.shared";
    public static final String SHARED_ACTION = "comments.action.shared";

    private static final String EVALUATION_PREFIX = "comments.evaluation.channel.";
    private static final String ACTION_PREFIX = "comments.action.channel.";

    private QueueNames() {
    }

    public static String exchange(CommentStage stage) {
        return stage == CommentStage.EVALUATION ? EVALUATION_EXCHANGE : ACTION_EXCHANGE;
    }

    public static String sharedQueue(CommentStage stage) {
        return stage == CommentStage.EVALUATION ? SHARED_EVALUATION : SHARED_ACTION;
    }

    public static String dedicatedQueue(CommentStage stage, String channelId) {
        String safeChannel = channelId == null ? "unknown"
                : channelId.replaceAll("[^A-Za-z0-9_.-]", "_");
        return (stage == CommentStage.EVALUATION ? EVALUATION_PREFIX : ACTION_PREFIX) + safeChannel;
    }

    public static String routingKey(CommentStage stage, String channelId, boolean dedicated) {
        String prefix = stage == CommentStage.EVALUATION ? "evaluation" : "action";
        if (!dedicated) {
            return prefix + ".shared";
        }
        String safeChannel = channelId == null ? "unknown"
                : channelId.replaceAll("[^A-Za-z0-9_.-]", "_");
        return prefix + ".channel." + safeChannel;
    }

    public static CommentStage stageFromQueue(String queueName) {
        if (queueName == null) {
            return CommentStage.EVALUATION;
        }
        return queueName.startsWith(ACTION_PREFIX) || queueName.equals(SHARED_ACTION)
                ? CommentStage.ACTION : CommentStage.EVALUATION;
    }
}
