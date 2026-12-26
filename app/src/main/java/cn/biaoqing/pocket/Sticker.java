package cn.biaoqing.pocket;

final class Sticker {
    final String key, name, text, labels, tags, index;
    final boolean star;
    final int status;
    final long used;
    Sticker(String key, String name, String text, String labels, String tags,
            boolean star, int status, long used) {
        this.key=key;
        this.name=name;
        this.text=text;
        this.labels=labels;
        this.tags=tags;
        this.star=star;
        this.status=status;
        this.used=used;
        index=Finder.clean(tags)+" "+Finder.clean(text)+" "+Finder.clean(labels)+" "+Finder.clean(name);
    }
    boolean demo() { return key.startsWith("demo"); }
}
