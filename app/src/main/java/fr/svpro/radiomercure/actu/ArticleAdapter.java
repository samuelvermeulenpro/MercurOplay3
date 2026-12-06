package fr.svpro.radiomercure.actu;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import fr.svpro.radiomercure.R;
import fr.svpro.radiomercure.util.RelativeDates;

/** News cards of the "Actu" tab. */
public class ArticleAdapter extends RecyclerView.Adapter<ArticleAdapter.ViewHolder> {

    public interface OnArticleClickListener {
        void onArticleClick(Article article);
    }

    private static final Duration NEW_BADGE_WINDOW = Duration.ofHours(24);

    private final List<Article> articles = new ArrayList<>();
    private final OnArticleClickListener listener;

    public ArticleAdapter(OnArticleClickListener listener) {
        this.listener = listener;
    }

    public void submitList(List<Article> newArticles) {
        articles.clear();
        articles.addAll(newArticles);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_article, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Article article = articles.get(position);
        Context context = holder.itemView.getContext();

        holder.category.setText(article.category);
        holder.category.setVisibility(article.category.isEmpty() ? View.GONE : View.VISIBLE);
        holder.title.setText(article.title);
        holder.excerpt.setText(article.excerpt);
        holder.excerpt.setVisibility(article.excerpt.isEmpty() ? View.GONE : View.VISIBLE);

        Instant published = article.publishedAt > 0 ? Instant.ofEpochMilli(article.publishedAt) : null;
        String date = published != null ? RelativeDates.format(context, published) : "";
        if (!date.isEmpty() && !article.author.isEmpty()) {
            holder.meta.setText(context.getString(R.string.live_latest_subtitle_format, date, article.author));
        } else {
            holder.meta.setText(date.isEmpty() ? article.author : date);
        }
        holder.badgeNew.setVisibility(published != null
                && Duration.between(published, Instant.now()).compareTo(NEW_BADGE_WINDOW) < 0
                ? View.VISIBLE : View.GONE);

        if (article.imageUrl.isEmpty()) {
            Glide.with(context).clear(holder.image);
            holder.image.setImageResource(R.drawable.ic_placeholder_cover);
        } else {
            Glide.with(context)
                    .load(article.imageUrl)
                    .placeholder(R.color.divider)
                    .error(R.drawable.ic_placeholder_cover)
                    .into(holder.image);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onArticleClick(article);
        });
    }

    @Override
    public int getItemCount() {
        return articles.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView badgeNew;
        final TextView category;
        final TextView title;
        final TextView excerpt;
        final TextView meta;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.imageArticle);
            badgeNew = itemView.findViewById(R.id.badgeNew);
            category = itemView.findViewById(R.id.textCategory);
            title = itemView.findViewById(R.id.textTitle);
            excerpt = itemView.findViewById(R.id.textExcerpt);
            meta = itemView.findViewById(R.id.textMeta);
        }
    }
}
